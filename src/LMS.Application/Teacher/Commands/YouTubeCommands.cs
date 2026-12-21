using System.Text.Json;
using System.Text.RegularExpressions;
using FluentValidation;
using LMS.Application.Common;
using LMS.Application.Teacher.Dtos;
using LMS.Domain.Entities;
using MediatR;
using Microsoft.EntityFrameworkCore;

namespace LMS.Application.Teacher.Commands;

// ---------------- Link parsing -----------------------------------------------

/// <summary>What a pasted YouTube link points at: exactly one of the two is set.</summary>
public record YouTubeLink(string? PlaylistId, string? Channel)
{
    public static YouTubeLink? Parse(string? url)
    {
        if (!Uri.TryCreate(url?.Trim(), UriKind.Absolute, out var u)
            || !Regex.IsMatch(u.Host, @"^((www|m)\.)?(youtube\.com|youtu\.be)$", RegexOptions.IgnoreCase))
        {
            return null;
        }

        // A video opened from a playlist (watch?v=..&list=..) counts as that playlist.
        var list = Regex.Match(u.Query, @"[?&]list=([\w-]{1,100})(&|$)");
        if (list.Success) return new(list.Groups[1].Value, null);

        // /@handle, /@handle/playlists, /channel/UC...
        var channel = Regex.Match(Uri.UnescapeDataString(u.AbsolutePath), @"^/(?:(@[^/]+)|channel/(UC[\w-]+))(/|$)");
        return channel.Success ? new(null, channel.Groups[1].Value + channel.Groups[2].Value) : null;
    }
}

// ---------------- Import -----------------------------------------------------

/// <summary>A playlist link makes one course; a channel link makes one per public playlist.</summary>
public record ImportYouTubeCommand(string Url, string Category) : IRequest<YouTubeImportResultDto>;

public class ImportYouTubeCommandValidator : AbstractValidator<ImportYouTubeCommand>
{
    public ImportYouTubeCommandValidator()
    {
        RuleFor(x => x.Url).Must(u => YouTubeLink.Parse(u) is not null)
            .WithMessage("Paste a YouTube playlist link, or a channel link like https://www.youtube.com/@name.");
        RuleFor(x => x.Category).NotEmpty().MaximumLength(80);
    }
}

public class ImportYouTubeCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser, IYouTubeClient youTube)
    : IRequestHandler<ImportYouTubeCommand, YouTubeImportResultDto>
{
    public async Task<YouTubeImportResultDto> Handle(ImportYouTubeCommand request, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var link = YouTubeLink.Parse(request.Url)!;
        IReadOnlyList<YouTubePlaylist> playlists = link.PlaylistId is { } id
            ? [await youTube.GetPlaylistAsync(id, ct)]
            : await youTube.GetChannelPlaylistsAsync(link.Channel!, ct);

        var result = new YouTubeImportResultDto();
        foreach (var p in playlists)
        {
            var course = await db.Courses.FirstOrDefaultAsync(c => c.TeacherId == teacherId && c.YouTubePlaylistId == p.Id, ct);
            if (course is null)
            {
                var now = DateTime.UtcNow;
                course = new Course
                {
                    Id = Guid.NewGuid(),
                    TeacherId = teacherId,
                    OrganizationId = currentUser.GetOrganizationId(),
                    BranchId = currentUser.GetBranchId(),
                    Title = YouTubeSync.Cut(p.Title, 200),
                    Description = YouTubeSync.Cut(string.IsNullOrWhiteSpace(p.Description) ? p.Title : p.Description, 4000),
                    Category = request.Category.Trim(),
                    ThumbnailUrl = p.ThumbnailUrl,
                    IsPublished = false, // a draft, like every new course
                    YouTubePlaylistId = p.Id,
                    CreatedAt = now,
                    UpdatedAt = now,
                };
                db.Courses.Add(course);
                result.CoursesCreated++;
            }
            // Saves course by course: if YouTube fails halfway, importing again carries on from there.
            result.LessonsAdded += await YouTubeSync.SyncAsync(db, youTube, course, ct);
        }
        return result;
    }
}

// ---------------- Sync now ---------------------------------------------------

public record SyncYouTubeCourseCommand(Guid CourseId) : IRequest<YouTubeImportResultDto>;

public class SyncYouTubeCourseCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser, IYouTubeClient youTube)
    : IRequestHandler<SyncYouTubeCourseCommand, YouTubeImportResultDto>
{
    public async Task<YouTubeImportResultDto> Handle(SyncYouTubeCourseCommand request, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var course = await db.Courses
            .FirstOrDefaultAsync(c => c.Id == request.CourseId
                && c.YouTubePlaylistId != null
                && (c.TeacherId == teacherId
                    || c.CoInstructors.Any(ci => ci.UserId == teacherId)), ct)
            ?? throw new KeyNotFoundException($"Course {request.CourseId} was not found or has no YouTube playlist.");

        return new YouTubeImportResultDto { LessonsAdded = await YouTubeSync.SyncAsync(db, youTube, course, ct) };
    }
}

// ---------------- Sync logic (shared with the background job) ----------------

public static class YouTubeSync
{
    /// <summary>
    /// Adds a lesson for each playlist video the course doesn't have yet, puts the lessons in playlist
    /// order, and saves. Never deletes a lesson (students may have progress on it) and never touches a
    /// lesson's title or published state, so the teacher's edits stay. Returns the number added.
    /// </summary>
    public static async Task<int> SyncAsync(IApplicationDbContext db, IYouTubeClient youTube, Course course, CancellationToken ct)
    {
        var videos = (await youTube.GetVideosAsync(course.YouTubePlaylistId!, ct)).DistinctBy(v => v.Id).ToList();

        var modules = await db.Modules.Include(m => m.Lessons)
            .Where(m => m.CourseId == course.Id).OrderBy(m => m.Order).ToListAsync(ct);
        var module = modules.FirstOrDefault(m => m.Lessons.Any(l => l.YouTubeVideoId != null)) ?? modules.FirstOrDefault();
        var now = DateTime.UtcNow;
        if (module is null)
        {
            module = new Module { Id = Guid.NewGuid(), CourseId = course.Id, Title = "Lessons", Order = 1, CreatedAt = now };
            db.Modules.Add(module);
        }

        var synced = module.Lessons.Where(l => l.YouTubeVideoId != null).ToDictionary(l => l.YouTubeVideoId!);
        // Lessons that aren't in the playlist (added by hand, or removed from it) go after it, in their own order.
        var others = module.Lessons.Where(l => videos.All(v => v.Id != l.YouTubeVideoId)).OrderBy(l => l.Order).ToList();

        var added = 0;
        var order = 0;
        foreach (var v in videos)
        {
            order++;
            if (synced.TryGetValue(v.Id, out var lesson))
            {
                lesson.Order = order;
                continue;
            }
            db.Lessons.Add(new Lesson
            {
                Id = Guid.NewGuid(),
                ModuleId = module.Id,
                Title = Cut(v.Title, 200),
                Type = "Video",
                Content = JsonSerializer.Serialize(new { videoUrl = $"https://www.youtube.com/watch?v={v.Id}" }),
                Order = order,
                IsPublished = true,
                YouTubeVideoId = v.Id,
                CreatedAt = now,
                UpdatedAt = now,
            });
            added++;
        }
        foreach (var l in others) l.Order = ++order;

        if (added > 0) course.UpdatedAt = now;
        await db.SaveChangesAsync(ct);
        return added;
    }

    /// <summary>Shortens without splitting an emoji in half, which Postgres would reject.</summary>
    internal static string Cut(string s, int max) =>
        s.Length <= max ? s : s[..(char.IsHighSurrogate(s[max - 1]) ? max - 1 : max)];
}
