using System.Net;
using System.Text.Json;
using LMS.Application.Common;

namespace LMS.WebAPI.Services.YouTube;

/// <summary>YouTube Data API v3 with an API key (public data only).</summary>
public class YouTubeClient(HttpClient http, IConfiguration config, ILogger<YouTubeClient> log) : IYouTubeClient
{
    public async Task<YouTubePlaylist> GetPlaylistAsync(string playlistId, CancellationToken ct) =>
        (await ListAsync($"playlists?part=snippet&id={Uri.EscapeDataString(playlistId)}", ct)).Select(ToPlaylist).FirstOrDefault()
        ?? throw new KeyNotFoundException("That playlist was not found. It must be public or unlisted.");

    public async Task<IReadOnlyList<YouTubePlaylist>> GetChannelPlaylistsAsync(string channel, CancellationToken ct)
    {
        if (channel.StartsWith('@'))
        {
            var found = await ListAsync($"channels?part=id&forHandle={Uri.EscapeDataString(channel)}", ct);
            channel = found.Count > 0
                ? found[0].GetProperty("id").GetString()!
                : throw new KeyNotFoundException($"YouTube has no channel called {channel}.");
        }
        var playlists = await ListAsync($"playlists?part=snippet&channelId={Uri.EscapeDataString(channel)}", ct);
        return playlists.Count > 0
            ? playlists.Select(ToPlaylist).ToList()
            : throw new KeyNotFoundException("That channel has no public playlists.");
    }

    public async Task<IReadOnlyList<YouTubeVideo>> GetVideosAsync(string playlistId, CancellationToken ct) =>
        (await ListAsync($"playlistItems?part=snippet,contentDetails&playlistId={Uri.EscapeDataString(playlistId)}", ct))
            // Private and deleted videos stay in the list but have no publish date.
            .Where(i => i.GetProperty("contentDetails").TryGetProperty("videoPublishedAt", out _))
            .Select(i => new YouTubeVideo(
                i.GetProperty("contentDetails").GetProperty("videoId").GetString()!,
                i.GetProperty("snippet").GetProperty("title").GetString()!))
            .ToList();

    private static YouTubePlaylist ToPlaylist(JsonElement p)
    {
        var s = p.GetProperty("snippet");
        string? thumbnail = null;
        if (s.TryGetProperty("thumbnails", out var t)
            && (t.TryGetProperty("high", out var size) || t.TryGetProperty("default", out size)))
        {
            thumbnail = size.GetProperty("url").GetString();
        }
        return new(p.GetProperty("id").GetString()!, s.GetProperty("title").GetString()!,
            s.GetProperty("description").GetString() ?? "", thumbnail);
    }

    /// <summary>All items of a list call, following its pages of 50.</summary>
    private async Task<List<JsonElement>> ListAsync(string request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(config["YouTube:ApiKey"]))
            throw new InvalidOperationException("YouTube is not set up on this site yet: the YouTube API key is missing.");

        var items = new List<JsonElement>();
        string? page = null;
        do
        {
            JsonElement body;
            try
            {
                using var res = await http.GetAsync($"{request}&maxResults=50{(page is null ? "" : $"&pageToken={Uri.EscapeDataString(page)}")}", ct);
                if (res.StatusCode == HttpStatusCode.NotFound)
                    throw new KeyNotFoundException("That playlist was not found. It must be public or unlisted.");
                if (!res.IsSuccessStatusCode)
                {
                    log.LogWarning("[youtube] {Status}: {Body}", (int)res.StatusCode, await res.Content.ReadAsStringAsync(ct));
                    throw new InvalidOperationException("YouTube refused the request. The API key may be wrong, or today's quota used up.");
                }
                body = await res.Content.ReadFromJsonAsync<JsonElement>(ct);
            }
            catch (Exception ex) when (ex is HttpRequestException || (ex is TaskCanceledException && !ct.IsCancellationRequested))
            {
                throw new InvalidOperationException("YouTube could not be reached. Try again in a moment.", ex);
            }
            if (body.TryGetProperty("items", out var list)) items.AddRange(list.EnumerateArray());
            page = body.TryGetProperty("nextPageToken", out var next) ? next.GetString() : null;
        } while (page is not null);
        return items;
    }
}
