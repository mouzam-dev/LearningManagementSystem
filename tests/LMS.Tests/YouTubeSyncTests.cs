using System.Net;
using System.Text;
using FluentAssertions;
using LMS.Application.Common;
using LMS.Application.Teacher.Commands;
using LMS.Domain.Entities;
using LMS.Infrastructure.Persistence;
using LMS.WebAPI.Services.YouTube;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Logging.Abstractions;
using Moq;

namespace LMS.Tests;

public class YouTubeSyncTests
{
    private readonly DbContextOptions<ApplicationDbContext> _options = new DbContextOptionsBuilder<ApplicationDbContext>()
        .UseInMemoryDatabase(Guid.NewGuid().ToString()).Options;
    private readonly Guid _teacher = Guid.NewGuid();
    private readonly FakeYouTube _youTube = new();

    private sealed class FakeYouTube : IYouTubeClient
    {
        public readonly Dictionary<string, string[]> Playlists = [];

        public Task<YouTubePlaylist> GetPlaylistAsync(string id, CancellationToken ct) =>
            Task.FromResult(new YouTubePlaylist(id, $"Title {id}", "", null));

        public Task<IReadOnlyList<YouTubePlaylist>> GetChannelPlaylistsAsync(string channel, CancellationToken ct) =>
            Task.FromResult<IReadOnlyList<YouTubePlaylist>>(Playlists.Keys.Select(k => new YouTubePlaylist(k, $"Title {k}", "About", null)).ToList());

        public Task<IReadOnlyList<YouTubeVideo>> GetVideosAsync(string id, CancellationToken ct) =>
            Playlists.TryGetValue(id, out var videos)
                ? Task.FromResult<IReadOnlyList<YouTubeVideo>>(videos.Select(v => new YouTubeVideo(v, $"Video {v}")).ToList())
                : throw new KeyNotFoundException(id);
    }

    private ApplicationDbContext Db() => new(_options);

    // A new context per call, like one web request each.
    private async Task<(int Courses, int Lessons)> Import(string url)
    {
        await using var db = Db();
        var user = new Mock<ICurrentUserService>();
        user.Setup(u => u.GetUserId()).Returns(_teacher);
        var r = await new ImportYouTubeCommandHandler(db, user.Object, _youTube).Handle(new(url, "Fiqh"), default);
        return (r.CoursesCreated, r.LessonsAdded);
    }

    private async Task<List<Lesson>> Lessons()
    {
        await using var db = Db();
        return await db.Lessons.AsNoTracking().OrderBy(l => l.Order).ToListAsync();
    }

    [Theory]
    [InlineData("https://www.youtube.com/@Nibras-ul-Huda/playlists", null, "@Nibras-ul-Huda")]
    [InlineData("https://youtube.com/@name?si=abc", null, "@name")]
    [InlineData("https://www.youtube.com/channel/UCabc_-1/playlists", null, "UCabc_-1")]
    [InlineData("https://www.youtube.com/playlist?list=PLJt8XED78UNQ", "PLJt8XED78UNQ", null)]
    [InlineData("https://www.youtube.com/watch?v=1k8P7dX1XVo&list=PLab_c-1&index=2", "PLab_c-1", null)]
    [InlineData("https://youtu.be/1k8P7dX1XVo?list=PLabc", "PLabc", null)]
    public void Playlist_and_channel_links_are_understood(string url, string? playlist, string? channel) =>
        YouTubeLink.Parse(url).Should().Be(new YouTubeLink(playlist, channel));

    [Theory]
    [InlineData("")]
    [InlineData("not a link")]
    [InlineData("https://www.youtube.com/watch?v=1k8P7dX1XVo")]
    [InlineData("https://notyoutube.com/playlist?list=PLabc")]
    [InlineData("https://evil.com/youtube.com/@name")]
    public void Other_links_are_refused(string url) => YouTubeLink.Parse(url).Should().BeNull();

    [Fact]
    public async Task Playlist_becomes_a_draft_course_with_a_playable_lesson_per_video()
    {
        _youTube.Playlists["PL1"] = ["a", "b"];

        (await Import("https://www.youtube.com/playlist?list=PL1")).Should().Be((1, 2));

        await using var db = Db();
        var course = await db.Courses.SingleAsync();
        course.IsPublished.Should().BeFalse();
        course.TeacherId.Should().Be(_teacher);
        course.Description.Should().NotBeEmpty("the course form requires one");
        var lessons = await Lessons();
        lessons.Select(l => (l.Title, l.Order, l.IsPublished)).Should().Equal(("Video a", 1, true), ("Video b", 2, true));
        lessons[0].Content.Should().Contain("\"videoUrl\"").And.Contain("youtube.com/watch?v=a");
    }

    [Fact]
    public async Task Channel_makes_a_course_per_playlist_and_a_second_import_only_adds_what_is_new()
    {
        _youTube.Playlists["PL1"] = ["a"];
        _youTube.Playlists["PL2"] = ["a", "b"];
        (await Import("https://www.youtube.com/@name/playlists")).Should().Be((2, 3));

        _youTube.Playlists["PL3"] = ["c"];
        (await Import("https://www.youtube.com/@name/playlists")).Should().Be((1, 1));
    }

    [Fact]
    public async Task Sync_follows_playlist_order_and_keeps_teacher_edits_and_other_lessons()
    {
        _youTube.Playlists["PL1"] = ["a", "b", "c"];
        await Import("https://www.youtube.com/playlist?list=PL1");
        await using (var db = Db())
        {
            var a = await db.Lessons.SingleAsync(l => l.YouTubeVideoId == "a");
            (a.Title, a.IsPublished) = ("My title", false);
            db.Lessons.Add(new Lesson { Id = Guid.NewGuid(), ModuleId = a.ModuleId, Title = "Notes", Type = "Text", Order = 4 });
            await db.SaveChangesAsync();
        }

        // "c" left the playlist, "n" is new and first, "a" is listed twice.
        _youTube.Playlists["PL1"] = ["n", "b", "a", "a"];
        (await Import("https://www.youtube.com/playlist?list=PL1")).Should().Be((0, 1));

        var lessons = await Lessons();
        lessons.Select(l => l.Title).Should().Equal("Video n", "Video b", "My title", "Video c", "Notes");
        lessons.Select(l => l.Order).Should().Equal(1, 2, 3, 4, 5);
        lessons[2].IsPublished.Should().BeFalse();
    }

    [Fact]
    public async Task Sync_now_is_refused_for_someone_elses_course()
    {
        _youTube.Playlists["PL1"] = ["a"];
        await Import("https://www.youtube.com/playlist?list=PL1");
        await using var db = Db();
        var stranger = new Mock<ICurrentUserService>();
        stranger.Setup(u => u.GetUserId()).Returns(Guid.NewGuid());
        var handler = new SyncYouTubeCourseCommandHandler(db, stranger.Object, _youTube);

        await handler.Invoking(h => h.Handle(new((db.Courses.Single()).Id), default)).Should().ThrowAsync<KeyNotFoundException>();
    }

    [Fact]
    public async Task Background_sync_carries_on_past_a_failing_playlist_and_skips_archived_courses()
    {
        foreach (var p in new[] { "PL1", "PL2", "PL3" }) _youTube.Playlists[p] = [];
        await Import("https://www.youtube.com/@name");
        await using (var db = Db())
        {
            (await db.Courses.SingleAsync(c => c.YouTubePlaylistId == "PL3")).IsArchived = true;
            await db.SaveChangesAsync();
        }
        _youTube.Playlists.Remove("PL1");
        _youTube.Playlists["PL2"] = ["new"];
        _youTube.Playlists["PL3"] = ["archived"];
        await using var services = new ServiceCollection()
            .AddScoped<IApplicationDbContext>(_ => Db()).AddSingleton<IYouTubeClient>(_youTube).BuildServiceProvider();

        await new YouTubeSyncService(services.GetRequiredService<IServiceScopeFactory>(),
            new ConfigurationBuilder().Build(), NullLogger<YouTubeSyncService>.Instance).SyncAllAsync(default);

        (await Lessons()).Select(l => l.YouTubeVideoId).Should().Equal("new");
    }

    private sealed class Responses(params (HttpStatusCode, string)[] replies) : HttpMessageHandler
    {
        private int _next;
        public readonly List<string> Urls = [];

        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Urls.Add(request.RequestUri!.ToString());
            var (status, json) = replies[_next++];
            return Task.FromResult(new HttpResponseMessage(status) { Content = new StringContent(json, Encoding.UTF8, "application/json") });
        }
    }

    private static YouTubeClient Client(HttpMessageHandler handler, string? key = "test") => new(
        new HttpClient(handler) { BaseAddress = new Uri("https://yt.test/v3/") },
        new ConfigurationBuilder().AddInMemoryCollection([new("YouTube:ApiKey", key)]).Build(),
        NullLogger<YouTubeClient>.Instance);

    [Fact]
    public async Task Client_reads_every_page_and_leaves_out_private_videos()
    {
        var http = new Responses(
            (HttpStatusCode.OK, """{"nextPageToken":"P2","items":[{"snippet":{"title":"One"},"contentDetails":{"videoId":"v1","videoPublishedAt":"2026-01-01T00:00:00Z"}},{"snippet":{"title":"Private video"},"contentDetails":{"videoId":"v2"}}]}"""),
            (HttpStatusCode.OK, """{"items":[{"snippet":{"title":"Three"},"contentDetails":{"videoId":"v3","videoPublishedAt":"2026-01-01T00:00:00Z"}}]}"""));

        (await Client(http).GetVideosAsync("PL1", default)).Should().Equal(new YouTubeVideo("v1", "One"), new YouTubeVideo("v3", "Three"));

        http.Urls[1].Should().Contain("pageToken=P2");
    }

    [Fact]
    public async Task Client_explains_a_missing_key_a_refusal_and_a_missing_playlist()
    {
        await Client(new Responses(), key: "").Invoking(c => c.GetVideosAsync("PL1", default))
            .Should().ThrowAsync<InvalidOperationException>().WithMessage("*key is missing*");
        await Client(new Responses((HttpStatusCode.Forbidden, "{}"))).Invoking(c => c.GetVideosAsync("PL1", default))
            .Should().ThrowAsync<InvalidOperationException>().WithMessage("*refused*");
        await Client(new Responses((HttpStatusCode.NotFound, "{}"))).Invoking(c => c.GetVideosAsync("PL1", default))
            .Should().ThrowAsync<KeyNotFoundException>();
    }
}
