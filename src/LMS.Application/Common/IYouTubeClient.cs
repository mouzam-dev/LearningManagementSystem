namespace LMS.Application.Common;

public record YouTubePlaylist(string Id, string Title, string Description, string? ThumbnailUrl);

public record YouTubeVideo(string Id, string Title);

/// <summary>
/// Public YouTube data. Throws KeyNotFoundException when the playlist or channel isn't there (or is
/// private) and InvalidOperationException when YouTube can't be used right now (no key, quota, network).
/// </summary>
public interface IYouTubeClient
{
    Task<YouTubePlaylist> GetPlaylistAsync(string playlistId, CancellationToken ct);

    /// <param name="channel">"@handle" or a "UC..." channel id.</param>
    Task<IReadOnlyList<YouTubePlaylist>> GetChannelPlaylistsAsync(string channel, CancellationToken ct);

    /// <summary>The watchable videos in playlist order; private and deleted ones are left out.</summary>
    Task<IReadOnlyList<YouTubeVideo>> GetVideosAsync(string playlistId, CancellationToken ct);
}
