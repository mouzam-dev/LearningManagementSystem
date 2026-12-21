using FluentValidation;
using LMS.Application.Teacher.Commands;
using LMS.Application.Teacher.Dtos;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace LMS.WebAPI.Controllers;

/// <summary>Courses made from YouTube playlists.</summary>
public partial class TeacherController
{
    [HttpPost("youtube/import")]
    [ProducesResponseType(typeof(YouTubeImportResultDto), StatusCodes.Status200OK)]
    [ProducesResponseType(StatusCodes.Status400BadRequest)]
    [ProducesResponseType(StatusCodes.Status404NotFound)]
    [ProducesResponseType(StatusCodes.Status409Conflict)]
    public Task<ActionResult<YouTubeImportResultDto>> ImportYouTube([FromBody] ImportYouTubeCommand request, CancellationToken ct) =>
        YouTubeResult(() => _mediator.Send(request, ct));

    [HttpPost("courses/{courseId:guid}/youtube/sync")]
    [ProducesResponseType(typeof(YouTubeImportResultDto), StatusCodes.Status200OK)]
    [ProducesResponseType(StatusCodes.Status404NotFound)]
    [ProducesResponseType(StatusCodes.Status409Conflict)]
    public Task<ActionResult<YouTubeImportResultDto>> SyncYouTubeCourse(Guid courseId, CancellationToken ct) =>
        YouTubeResult(() => _mediator.Send(new SyncYouTubeCourseCommand(courseId), ct));

    private async Task<ActionResult<YouTubeImportResultDto>> YouTubeResult(Func<Task<YouTubeImportResultDto>> run)
    {
        try { return Ok(await run()); }
        catch (ValidationException ex) { return ValidationProblem(BuildModelState(ex)); }
        catch (KeyNotFoundException ex) { return NotFound(new { message = ex.Message }); }
        catch (InvalidOperationException ex) { return Conflict(new { message = ex.Message }); }
        catch (DbUpdateException)
        {
            // The unique indexes stopped a second sync of the same playlist running at the same time.
            return Conflict(new { message = "This playlist is already being synced. Try again in a moment." });
        }
    }
}
