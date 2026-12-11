using FluentValidation;
using LMS.Application.Common;
using LMS.Application.Tajweed;
using LMS.Domain.Constants;
using LMS.Domain.Enums;
using MediatR;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace LMS.WebAPI.Controllers;

/// <summary>
/// Quran with Tajweed: Noorani Qaida first, then the Qur'an. Students resume where they stopped,
/// practise daily homework their teacher recites, and can send their own recitation back.
/// Teachers set homework for one or many of their students and follow each student's progress.
/// Recordings and the Qaida PDF are stored in the database and served only through this controller.
/// </summary>
[ApiController]
[Authorize]
public class TajweedController(IMediator mediator) : ControllerBase
{
    private const long MaxAudioRequest = TajweedRules.MaxAudioBytes + 1024 * 1024;
    private const long MaxPdfRequest = TajweedRules.MaxPdfBytes + 1024 * 1024;

    // ---- Shared (any signed-in user) ---------------------------------------------------------

    [HttpGet("api/tajweed/qaida")]
    public async Task<ActionResult<QaidaDto>> GetQaida(CancellationToken ct)
        => Ok(await mediator.Send(new GetQaidaQuery(), ct));

    [HttpGet("api/tajweed/surahs")]
    public async Task<ActionResult<IReadOnlyList<TajweedSurahDto>>> GetSurahs(CancellationToken ct)
        => Ok(await mediator.Send(new GetTajweedSurahsQuery(), ct));

    [HttpGet("api/tajweed/surahs/{surah:int}/verses")]
    public Task<ActionResult> GetVerses(int surah, [FromQuery] int? from, [FromQuery] int? to, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(new GetTajweedVersesQuery(surah, from, to), ct)));

    /// <summary>A recitation or the Qaida PDF. 404 when it doesn't exist or isn't the caller's to hear.</summary>
    [HttpGet("api/tajweed/files/{id:guid}")]
    public async Task<IActionResult> GetFile(Guid id, CancellationToken ct)
    {
        var file = await mediator.Send(new GetTajweedFileQuery(id), ct);
        if (file is null) return NotFound();
        // Files never change (a new upload gets a new id), so the browser may keep its own copy.
        Response.Headers.CacheControl = "private, max-age=31536000, immutable";
        return File(file.Data, file.ContentType, enableRangeProcessing: true);
    }

    // ---- Admin: the Qaida edition --------------------------------------------------------------

    public class UploadQaidaRequest
    {
        public string Title { get; set; } = string.Empty;
        public string SourceNote { get; set; } = string.Empty;
        public int PageCount { get; set; }
        public IFormFile? File { get; set; }
    }

    [HttpPut("api/tajweed/qaida/book")]
    [Authorize(Roles = Roles.SuperAdmin)]
    [RequestSizeLimit(MaxPdfRequest)]
    [RequestFormLimits(MultipartBodyLengthLimit = MaxPdfRequest)]
    public Task<ActionResult> UploadQaidaBook([FromForm] UploadQaidaRequest req, CancellationToken ct)
        => Run(async () =>
        {
            if (req.File is null) return Bad("Choose the Qaida PDF.");
            var file = await ReadAsync(req.File, TajweedRules.MaxPdfBytes, ct);
            if (file is null) return Bad("The PDF is larger than 40 MB.");
            return Ok(await mediator.Send(new UploadQaidaBookCommand(req.Title, req.SourceNote, req.PageCount, file), ct));
        });

    [HttpPut("api/tajweed/qaida/lessons")]
    [Authorize(Roles = Roles.SuperAdmin)]
    public Task<ActionResult> SaveQaidaLessons([FromBody] List<QaidaLessonDto> lessons, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(new SaveQaidaLessonsCommand(lessons), ct)));

    // ---- Student -------------------------------------------------------------------------------

    [HttpGet("api/student/tajweed")]
    [Authorize(Roles = Roles.Student)]
    public async Task<ActionResult<StudentTajweedOverviewDto>> GetMyOverview(CancellationToken ct)
        => Ok(await mediator.Send(new GetMyTajweedOverviewQuery(), ct));

    [HttpPut("api/student/tajweed/position")]
    [Authorize(Roles = Roles.Student)]
    public Task<ActionResult> SaveMyPosition([FromBody] SaveMyTajweedPositionCommand command, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(command, ct)));

    [HttpGet("api/student/tajweed/homework")]
    [Authorize(Roles = Roles.Student)]
    public Task<ActionResult> GetMyHomework([FromQuery] bool pendingOnly = false, [FromQuery] int page = 1, [FromQuery] int pageSize = 20, CancellationToken ct = default)
        => Run(async () => Ok(await mediator.Send(new GetMyTajweedHomeworkQuery(pendingOnly, page, pageSize), ct)));

    [HttpPost("api/student/tajweed/homework/{assignmentId:int}/practised")]
    [Authorize(Roles = Roles.Student)]
    public Task<ActionResult> MarkPractised(int assignmentId, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(new MarkTajweedPractisedCommand(assignmentId), ct)));

    [HttpPost("api/student/tajweed/homework/{assignmentId:int}/recording")]
    [Authorize(Roles = Roles.Student)]
    [RequestSizeLimit(MaxAudioRequest)]
    [RequestFormLimits(MultipartBodyLengthLimit = MaxAudioRequest)]
    public Task<ActionResult> SubmitRecording(int assignmentId, IFormFile? audio, CancellationToken ct)
        => Run(async () =>
        {
            if (audio is null) return Bad("Record your recitation first.");
            var file = await ReadAsync(audio, TajweedRules.MaxAudioBytes, ct);
            if (file is null) return Bad("The recording is larger than 10 MB.");
            return Ok(await mediator.Send(new SubmitTajweedRecordingCommand(assignmentId, file), ct));
        });

    // ---- Teacher -------------------------------------------------------------------------------

    [HttpGet("api/teacher/tajweed/students")]
    [Authorize(Roles = Roles.Teacher)]
    public Task<ActionResult> GetStudents([FromQuery] string? search, [FromQuery] int page = 1, [FromQuery] int pageSize = 25, CancellationToken ct = default)
        => Run(async () => Ok(await mediator.Send(new GetTeacherTajweedStudentsQuery(search, page, pageSize), ct)));

    [HttpGet("api/teacher/tajweed/students/{studentId:guid}")]
    [Authorize(Roles = Roles.Teacher)]
    public Task<ActionResult> GetStudent(Guid studentId, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(new GetTeacherTajweedStudentQuery(studentId), ct)));

    public record PositionRequest(TajweedTrack Track, int QaidaLessonNumber, int QaidaPage, int SurahNumber, int AyahNumber);

    [HttpPut("api/teacher/tajweed/students/{studentId:guid}/position")]
    [Authorize(Roles = Roles.Teacher)]
    public Task<ActionResult> SetStudentPosition(Guid studentId, [FromBody] PositionRequest req, CancellationToken ct)
        => Run(async () => Ok(await mediator.Send(new SetStudentTajweedPositionCommand(
            studentId, req.Track, req.QaidaLessonNumber, req.QaidaPage, req.SurahNumber, req.AyahNumber), ct)));

    [HttpGet("api/teacher/tajweed/homework")]
    [Authorize(Roles = Roles.Teacher)]
    public Task<ActionResult> GetHomework([FromQuery] bool needsReview = false, [FromQuery] int page = 1, [FromQuery] int pageSize = 10, CancellationToken ct = default)
        => Run(async () => Ok(await mediator.Send(new GetTeacherTajweedHomeworkQuery(needsReview, page, pageSize), ct)));

    public class CreateHomeworkRequest
    {
        public string Title { get; set; } = string.Empty;
        public string? Instructions { get; set; }
        public TajweedTrack Track { get; set; }
        public int? QaidaLessonNumber { get; set; }
        public int? PageFrom { get; set; }
        public int? PageTo { get; set; }
        public int? SurahNumber { get; set; }
        public int? AyahFrom { get; set; }
        public int? AyahTo { get; set; }
        public DateOnly DueDate { get; set; }
        public List<Guid> StudentIds { get; set; } = new();
        public IFormFile? Audio { get; set; }
    }

    [HttpPost("api/teacher/tajweed/homework")]
    [Authorize(Roles = Roles.Teacher)]
    [RequestSizeLimit(MaxAudioRequest)]
    [RequestFormLimits(MultipartBodyLengthLimit = MaxAudioRequest)]
    public Task<ActionResult> CreateHomework([FromForm] CreateHomeworkRequest req, CancellationToken ct)
        => Run(async () =>
        {
            UploadedFile? audio = null;
            if (req.Audio is not null)
            {
                audio = await ReadAsync(req.Audio, TajweedRules.MaxAudioBytes, ct);
                if (audio is null) return Bad("The recording is larger than 10 MB.");
            }
            var result = await mediator.Send(new CreateTajweedHomeworkCommand(
                req.Title, req.Instructions, req.Track, req.QaidaLessonNumber, req.PageFrom, req.PageTo,
                req.SurahNumber, req.AyahFrom, req.AyahTo, req.DueDate, req.StudentIds, audio), ct);
            return StatusCode(StatusCodes.Status201Created, result);
        });

    [HttpDelete("api/teacher/tajweed/homework/{homeworkId:int}")]
    [Authorize(Roles = Roles.Teacher)]
    public Task<ActionResult> DeleteHomework(int homeworkId, CancellationToken ct)
        => Run(async () =>
        {
            await mediator.Send(new DeleteTajweedHomeworkCommand(homeworkId), ct);
            return NoContent();
        });

    public class ReviewRequest
    {
        public string? Feedback { get; set; }
        public int? Rating { get; set; }
        public bool MoveOn { get; set; }
        public IFormFile? Audio { get; set; }
    }

    [HttpPost("api/teacher/tajweed/assignments/{assignmentId:int}/review")]
    [Authorize(Roles = Roles.Teacher)]
    [RequestSizeLimit(MaxAudioRequest)]
    [RequestFormLimits(MultipartBodyLengthLimit = MaxAudioRequest)]
    public Task<ActionResult> Review(int assignmentId, [FromForm] ReviewRequest req, CancellationToken ct)
        => Run(async () =>
        {
            UploadedFile? audio = null;
            if (req.Audio is not null)
            {
                audio = await ReadAsync(req.Audio, TajweedRules.MaxAudioBytes, ct);
                if (audio is null) return Bad("The recording is larger than 10 MB.");
            }
            return Ok(await mediator.Send(new ReviewTajweedAssignmentCommand(assignmentId, req.Feedback, req.Rating, req.MoveOn, audio), ct));
        });

    // ---- Helpers -------------------------------------------------------------------------------

    private static async Task<UploadedFile?> ReadAsync(IFormFile f, int maxBytes, CancellationToken ct)
    {
        if (f.Length > maxBytes) return null;
        using var ms = new MemoryStream((int)f.Length);
        await f.CopyToAsync(ms, ct);
        return new UploadedFile(ms.ToArray(), f.ContentType ?? string.Empty);
    }

    private ActionResult Bad(string message) => ValidationProblem(new ValidationProblemDetails(
        new Dictionary<string, string[]> { [string.Empty] = new[] { message } }));

    /// <summary>Maps the handlers' exceptions: validation -> 400 with field errors, not found -> 404.</summary>
    private async Task<ActionResult> Run(Func<Task<ActionResult>> action)
    {
        try { return await action(); }
        catch (KeyNotFoundException ex) { return NotFound(new { message = ex.Message }); }
        catch (ValidationException ex)
        {
            if (!ex.Errors.Any()) return Bad(ex.Message);
            return ValidationProblem(new ValidationProblemDetails(ex.Errors
                .GroupBy(e => e.PropertyName)
                .ToDictionary(g => g.Key, g => g.Select(e => e.ErrorMessage).ToArray())));
        }
    }
}
