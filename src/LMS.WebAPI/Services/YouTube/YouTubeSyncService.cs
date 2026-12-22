using LMS.Application.Common;
using LMS.Application.Teacher.Commands;
using Microsoft.EntityFrameworkCore;

namespace LMS.WebAPI.Services.YouTube;

/// <summary>Every hour, adds new playlist videos to the courses linked to YouTube.</summary>
public class YouTubeSyncService(IServiceScopeFactory scopes, IConfiguration config, ILogger<YouTubeSyncService> log) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        if (string.IsNullOrWhiteSpace(config["YouTube:ApiKey"]))
        {
            log.LogInformation("[youtube] YouTube:ApiKey not set; playlist sync is off");
            return;
        }

        // Checks the clock each minute rather than waiting an hour: Fly suspends the idle machine, and
        // timers don't count that time.
        var next = DateTime.MinValue;
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(1));
        do
        {
            if (DateTime.UtcNow < next) continue;
            next = DateTime.UtcNow.AddHours(1);
            try { await SyncAllAsync(stoppingToken); }
            catch (Exception ex) when (!stoppingToken.IsCancellationRequested)
            {
                log.LogWarning(ex, "[youtube] sync failed; trying again in an hour");
            }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }

    public async Task SyncAllAsync(CancellationToken ct)
    {
        List<Guid> ids;
        using (var scope = scopes.CreateScope())
        {
            ids = await scope.ServiceProvider.GetRequiredService<IApplicationDbContext>().Courses
                .Where(c => c.YouTubePlaylistId != null && !c.IsArchived).Select(c => c.Id).ToListAsync(ct);
        }

        foreach (var id in ids)
        {
            // A scope per course, so one that fails to save can't break the rest.
            using var scope = scopes.CreateScope();
            var db = scope.ServiceProvider.GetRequiredService<IApplicationDbContext>();
            var course = await db.Courses.FirstOrDefaultAsync(c => c.Id == id, ct);
            if (course is null) continue;
            try
            {
                var added = await YouTubeSync.SyncAsync(db, scope.ServiceProvider.GetRequiredService<IYouTubeClient>(), course, ct);
                if (added > 0) log.LogInformation("[youtube] {Count} new lessons in course {CourseId}", added, id);
            }
            catch (Exception ex) when (!ct.IsCancellationRequested)
            {
                log.LogWarning(ex, "[youtube] could not sync course {CourseId}", id);
            }
        }
    }
}
