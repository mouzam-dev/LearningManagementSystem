using FluentValidation;
using LMS.Application.Common;
using LMS.Domain.Entities;
using LMS.Domain.Enums;
using MediatR;
using Microsoft.EntityFrameworkCore;

namespace LMS.Application.Tajweed;

public record TeacherTajweedStudentDto(
    Guid StudentId, string Name, string Email, TajweedPositionDto Position,
    int Pending, int AwaitingReview, int Reviewed, DateTime? LastActivity);

public record TeacherAssignmentDto(
    int AssignmentId, Guid StudentId, string StudentName, TajweedAssignmentStatus Status,
    int PracticeCount, DateTime? PractisedAt, Guid? StudentAudioFileId, DateTime? SubmittedAt,
    string? Feedback, int? Rating, Guid? FeedbackAudioFileId, DateTime? ReviewedAt);

public record TeacherHomeworkDto(
    int Id, string Title, string? Instructions, TajweedTrack Track,
    int? QaidaLessonNumber, int? PageFrom, int? PageTo,
    int? SurahNumber, string? SurahName, int? AyahFrom, int? AyahTo,
    DateOnly DueDate, DateTime CreatedAt, Guid? AudioFileId,
    IReadOnlyList<TeacherAssignmentDto> Students);

public record TeacherTajweedStudentDetailDto(
    Guid StudentId, string Name, string Email, TajweedPositionDto Position, IReadOnlyList<StudentHomeworkDto> Homework);

internal static class TeacherHomeworkProjection
{
    public static IQueryable<TeacherHomeworkDto> Project(IQueryable<TajweedHomework> q, IApplicationDbContext db) =>
        q.Select(h => new TeacherHomeworkDto(
            h.Id, h.Title, h.Instructions, h.Track, h.QaidaLessonNumber, h.PageFrom, h.PageTo,
            h.SurahNumber,
            db.QuranSurahs.Where(s => s.Number == h.SurahNumber).Select(s => s.NameTransliterated).FirstOrDefault(),
            h.AyahFrom, h.AyahTo, h.DueDate, h.CreatedAt, h.AudioFileId,
            h.Assignments.OrderBy(a => a.Student.FirstName).ThenBy(a => a.Student.LastName)
                .Select(a => new TeacherAssignmentDto(
                    a.Id, a.StudentId, a.Student.FirstName + " " + a.Student.LastName, a.Status,
                    a.PracticeCount, a.PractisedAt, a.StudentAudioFileId, a.SubmittedAt,
                    a.Feedback, a.Rating, a.FeedbackAudioFileId, a.ReviewedAt))
                .ToList()));
}

// ---- Students & progress -------------------------------------------------------------------

/// <summary>
/// Tajweed progress of every active student in the teacher's courses: where they are, and how their
/// homework stands. Most recently active first; students who haven't started are included.
/// </summary>
public record GetTeacherTajweedStudentsQuery(string? Search, int Page = 1, int PageSize = 25)
    : IRequest<PagedResult<TeacherTajweedStudentDto>>;

public class GetTeacherTajweedStudentsQueryValidator : AbstractValidator<GetTeacherTajweedStudentsQuery>
{
    public GetTeacherTajweedStudentsQueryValidator()
    {
        RuleFor(x => x.Page).GreaterThanOrEqualTo(1);
        RuleFor(x => x.PageSize).InclusiveBetween(1, 200);
        RuleFor(x => x.Search).MaximumLength(100);
    }
}

public class GetTeacherTajweedStudentsQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetTeacherTajweedStudentsQuery, PagedResult<TeacherTajweedStudentDto>>
{
    public async Task<PagedResult<TeacherTajweedStudentDto>> Handle(GetTeacherTajweedStudentsQuery r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var students = TajweedRules.TeacherStudents(db, teacherId).AsNoTracking();
        if (!string.IsNullOrWhiteSpace(r.Search))
        {
            var s = r.Search.Trim().ToLower();
            students = students.Where(u => (u.FirstName + " " + u.LastName).ToLower().Contains(s) || u.Email.ToLower().Contains(s));
        }

        var total = await students.CountAsync(ct);
        var rows = await students
            .Select(u => new
            {
                u.Id,
                Name = u.FirstName + " " + u.LastName,
                u.Email,
                Pos = db.TajweedPositions.FirstOrDefault(p => p.UserId == u.Id),
                // Only this teacher's homework counts toward their view.
                Pending = db.TajweedAssignments.Count(a => a.StudentId == u.Id && a.Homework.TeacherId == teacherId
                    && (a.Status == TajweedAssignmentStatus.Assigned || a.Status == TajweedAssignmentStatus.Practised)),
                Awaiting = db.TajweedAssignments.Count(a => a.StudentId == u.Id && a.Homework.TeacherId == teacherId
                    && a.Status == TajweedAssignmentStatus.Submitted),
                Reviewed = db.TajweedAssignments.Count(a => a.StudentId == u.Id && a.Homework.TeacherId == teacherId
                    && a.Status == TajweedAssignmentStatus.Reviewed),
                Last = db.TajweedPositions.Where(p => p.UserId == u.Id).Max(p => (DateTime?)p.UpdatedAt),
                LastHw = db.TajweedAssignments.Where(a => a.StudentId == u.Id)
                    .Max(a => (DateTime?)(a.SubmittedAt ?? a.PractisedAt)),
            })
            .OrderByDescending(x => x.Awaiting).ThenByDescending(x => x.Last.HasValue).ThenByDescending(x => x.Last).ThenBy(x => x.Name)
            .Skip((r.Page - 1) * r.PageSize).Take(r.PageSize)
            .ToListAsync(ct);

        var items = rows.Select(x => new TeacherTajweedStudentDto(
            x.Id, x.Name, x.Email, TajweedRules.ToDto(x.Pos), x.Pending, x.Awaiting, x.Reviewed,
            x.Last is null ? x.LastHw : x.LastHw is null ? x.Last : (x.Last > x.LastHw ? x.Last : x.LastHw))).ToList();
        return new PagedResult<TeacherTajweedStudentDto> { Items = items, Page = r.Page, PageSize = r.PageSize, TotalCount = total };
    }
}

public record GetTeacherTajweedStudentQuery(Guid StudentId) : IRequest<TeacherTajweedStudentDetailDto>;

public class GetTeacherTajweedStudentQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetTeacherTajweedStudentQuery, TeacherTajweedStudentDetailDto>
{
    public async Task<TeacherTajweedStudentDetailDto> Handle(GetTeacherTajweedStudentQuery r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var student = await TajweedRules.TeacherStudents(db, teacherId).AsNoTracking()
            .Where(u => u.Id == r.StudentId)
            .Select(u => new { u.Id, Name = u.FirstName + " " + u.LastName, u.Email })
            .FirstOrDefaultAsync(ct) ?? throw new KeyNotFoundException("Student not found in your courses.");
        var pos = await db.TajweedPositions.AsNoTracking().FirstOrDefaultAsync(p => p.UserId == r.StudentId, ct);
        var homework = await StudentHomeworkProjection.Project(
                db.TajweedAssignments.AsNoTracking()
                    .Where(a => a.StudentId == r.StudentId && a.Homework.TeacherId == teacherId)
                    .OrderByDescending(a => a.Homework.DueDate).ThenByDescending(a => a.Homework.CreatedAt).Take(50), db)
            .ToListAsync(ct);
        return new TeacherTajweedStudentDetailDto(student.Id, student.Name, student.Email, TajweedRules.ToDto(pos), homework);
    }
}

public record SetStudentTajweedPositionCommand(Guid StudentId, TajweedTrack Track, int QaidaLessonNumber, int QaidaPage, int SurahNumber, int AyahNumber)
    : IRequest<TajweedPositionDto>;

public class SetStudentTajweedPositionCommandValidator : AbstractValidator<SetStudentTajweedPositionCommand>
{
    public SetStudentTajweedPositionCommandValidator()
    {
        RuleFor(x => x.Track).IsInEnum();
        RuleFor(x => x.QaidaLessonNumber).InclusiveBetween(1, 100);
        RuleFor(x => x.QaidaPage).InclusiveBetween(1, 500);
        RuleFor(x => x.SurahNumber).InclusiveBetween(1, 114);
        RuleFor(x => x.AyahNumber).InclusiveBetween(1, 286);
    }
}

public class SetStudentTajweedPositionCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<SetStudentTajweedPositionCommand, TajweedPositionDto>
{
    public async Task<TajweedPositionDto> Handle(SetStudentTajweedPositionCommand r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        if (!await TajweedRules.TeacherStudents(db, teacherId).AnyAsync(u => u.Id == r.StudentId, ct))
            throw new KeyNotFoundException("Student not found in your courses.");
        return await TajweedRules.SavePositionAsync(db, r.StudentId, teacherId, r.Track, r.QaidaLessonNumber, r.QaidaPage, r.SurahNumber, r.AyahNumber, ct);
    }
}

// ---- Homework ------------------------------------------------------------------------------

/// <summary>Homework this teacher set, newest first. NeedsReview = only homework with a recording waiting.</summary>
public record GetTeacherTajweedHomeworkQuery(bool NeedsReview, int Page = 1, int PageSize = 10) : IRequest<PagedResult<TeacherHomeworkDto>>;

public class GetTeacherTajweedHomeworkQueryValidator : AbstractValidator<GetTeacherTajweedHomeworkQuery>
{
    public GetTeacherTajweedHomeworkQueryValidator()
    {
        RuleFor(x => x.Page).GreaterThanOrEqualTo(1);
        RuleFor(x => x.PageSize).InclusiveBetween(1, 50);
    }
}

public class GetTeacherTajweedHomeworkQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetTeacherTajweedHomeworkQuery, PagedResult<TeacherHomeworkDto>>
{
    public async Task<PagedResult<TeacherHomeworkDto>> Handle(GetTeacherTajweedHomeworkQuery r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var q = db.TajweedHomework.AsNoTracking().Where(h => h.TeacherId == teacherId);
        if (r.NeedsReview) q = q.Where(h => h.Assignments.Any(a => a.Status == TajweedAssignmentStatus.Submitted));
        var total = await q.CountAsync(ct);
        var items = await TeacherHomeworkProjection.Project(
                q.OrderByDescending(h => h.DueDate).ThenByDescending(h => h.CreatedAt)
                 .Skip((r.Page - 1) * r.PageSize).Take(r.PageSize), db)
            .ToListAsync(ct);
        return new PagedResult<TeacherHomeworkDto> { Items = items, Page = r.Page, PageSize = r.PageSize, TotalCount = total };
    }
}

public record CreateTajweedHomeworkCommand(
    string Title, string? Instructions, TajweedTrack Track,
    int? QaidaLessonNumber, int? PageFrom, int? PageTo,
    int? SurahNumber, int? AyahFrom, int? AyahTo,
    DateOnly DueDate, IReadOnlyList<Guid> StudentIds, UploadedFile? Audio) : IRequest<TeacherHomeworkDto>;

public class CreateTajweedHomeworkCommandValidator : AbstractValidator<CreateTajweedHomeworkCommand>
{
    public CreateTajweedHomeworkCommandValidator()
    {
        RuleFor(x => x.Title).NotEmpty().MaximumLength(200);
        RuleFor(x => x.Instructions).MaximumLength(2000);
        RuleFor(x => x.Track).IsInEnum();
        RuleFor(x => x.StudentIds).NotEmpty().WithMessage("Choose at least one student.")
            .Must(s => s.Count <= 200).WithMessage("Up to 200 students at a time.");
        When(x => x.Track == TajweedTrack.Qaida, () =>
        {
            RuleFor(x => x.QaidaLessonNumber).NotNull().InclusiveBetween(1, 100);
            RuleFor(x => x.PageTo).GreaterThanOrEqualTo(x => x.PageFrom).When(x => x.PageFrom.HasValue && x.PageTo.HasValue);
        });
        When(x => x.Track == TajweedTrack.Quran, () =>
        {
            RuleFor(x => x.SurahNumber).NotNull().InclusiveBetween(1, 114);
            RuleFor(x => x.AyahFrom).NotNull().GreaterThanOrEqualTo(1);
            RuleFor(x => x.AyahTo).NotNull().GreaterThanOrEqualTo(x => x.AyahFrom ?? 1);
        });
        RuleFor(x => x.Audio!)
            .Must(f => f.Data.Length <= TajweedRules.MaxAudioBytes).WithMessage("The recording is larger than 10 MB.")
            .Must(TajweedRules.IsAudio).WithMessage("The file is not a supported audio recording.")
            .When(x => x.Audio is not null);
    }
}

public class CreateTajweedHomeworkCommandHandler(
    IApplicationDbContext db, ICurrentUserService currentUser, INotificationService notifications)
    : IRequestHandler<CreateTajweedHomeworkCommand, TeacherHomeworkDto>
{
    public async Task<TeacherHomeworkDto> Handle(CreateTajweedHomeworkCommand r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();

        // Every student must be in one of this teacher's courses; one generic error otherwise.
        var wanted = r.StudentIds.Distinct().ToList();
        var allowed = await TajweedRules.TeacherStudents(db, teacherId).Where(u => wanted.Contains(u.Id)).Select(u => u.Id).ToListAsync(ct);
        if (allowed.Count != wanted.Count)
            throw new ValidationException("Some of the chosen students are not in your courses.");

        var hw = new TajweedHomework
        {
            TeacherId = teacherId,
            Title = r.Title.Trim(),
            Instructions = string.IsNullOrWhiteSpace(r.Instructions) ? null : r.Instructions.Trim(),
            Track = r.Track,
            DueDate = r.DueDate,
            CreatedAt = DateTime.UtcNow,
        };

        if (r.Track == TajweedTrack.Qaida)
        {
            var lesson = await db.QaidaLessons.AsNoTracking().FirstOrDefaultAsync(l => l.Number == r.QaidaLessonNumber, ct)
                ?? throw new ValidationException($"Qaida lesson {r.QaidaLessonNumber} was not found.");
            hw.QaidaLessonNumber = lesson.Number;
            hw.PageFrom = Math.Clamp(r.PageFrom ?? lesson.StartPage, lesson.StartPage, lesson.EndPage);
            hw.PageTo = Math.Clamp(r.PageTo ?? hw.PageFrom.Value, hw.PageFrom.Value, lesson.EndPage);
        }
        else
        {
            var verses = await db.QuranSurahs.AsNoTracking().Where(s => s.Number == r.SurahNumber)
                .Select(s => (int?)s.VerseCount).FirstOrDefaultAsync(ct)
                ?? throw new ValidationException($"Surah {r.SurahNumber} was not found.");
            if (r.AyahTo > verses)
                throw new ValidationException($"This surah has {verses} ayat.");
            hw.SurahNumber = r.SurahNumber;
            hw.AyahFrom = r.AyahFrom;
            hw.AyahTo = r.AyahTo;
        }

        if (r.Audio is not null)
        {
            var file = TajweedRules.NewFile(r.Audio, teacherId);
            db.TajweedFiles.Add(file);
            hw.AudioFileId = file.Id;
        }

        foreach (var id in wanted)
            hw.Assignments.Add(new TajweedAssignment { StudentId = id, Status = TajweedAssignmentStatus.Assigned });
        db.TajweedHomework.Add(hw);

        await notifications.FanOutAsync(wanted, "tajweed.homework", $"New Tajweed homework: {hw.Title}",
            $"Due {hw.DueDate:d MMM}. Listen to your teacher's recitation, repeat and practise.", ct);
        await db.SaveChangesAsync(ct);

        return await TeacherHomeworkProjection.Project(db.TajweedHomework.AsNoTracking().Where(h => h.Id == hw.Id), db).FirstAsync(ct);
    }
}

public record DeleteTajweedHomeworkCommand(int HomeworkId) : IRequest;

public class DeleteTajweedHomeworkCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<DeleteTajweedHomeworkCommand>
{
    public async Task Handle(DeleteTajweedHomeworkCommand r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var hw = await db.TajweedHomework.Include(h => h.Assignments)
            .FirstOrDefaultAsync(h => h.Id == r.HomeworkId && h.TeacherId == teacherId, ct)
            ?? throw new KeyNotFoundException("Homework not found.");

        var fileIds = hw.Assignments.SelectMany(a => new[] { a.StudentAudioFileId, a.FeedbackAudioFileId })
            .Append(hw.AudioFileId).OfType<Guid>().ToList();
        db.TajweedHomework.Remove(hw);
        await db.SaveChangesAsync(ct);
        if (fileIds.Count > 0) await TajweedRules.DeleteFilesAsync(db, fileIds, ct);
    }
}

/// <summary>
/// The teacher's review of one student's homework: written and/or spoken feedback and a rating.
/// MoveOn = move the student's position to just after this homework.
/// </summary>
public record ReviewTajweedAssignmentCommand(int AssignmentId, string? Feedback, int? Rating, bool MoveOn, UploadedFile? Audio)
    : IRequest<TeacherAssignmentDto>;

public class ReviewTajweedAssignmentCommandValidator : AbstractValidator<ReviewTajweedAssignmentCommand>
{
    public ReviewTajweedAssignmentCommandValidator()
    {
        RuleFor(x => x.Feedback).MaximumLength(2000);
        RuleFor(x => x.Rating).InclusiveBetween(1, 3).When(x => x.Rating.HasValue);
        RuleFor(x => x).Must(x => x.Rating.HasValue || !string.IsNullOrWhiteSpace(x.Feedback) || x.Audio is not null)
            .WithName("Feedback").WithMessage("Give a rating, a comment or a spoken reply.");
        RuleFor(x => x.Audio!)
            .Must(f => f.Data.Length <= TajweedRules.MaxAudioBytes).WithMessage("The recording is larger than 10 MB.")
            .Must(TajweedRules.IsAudio).WithMessage("The file is not a supported audio recording.")
            .When(x => x.Audio is not null);
    }
}

public class ReviewTajweedAssignmentCommandHandler(
    IApplicationDbContext db, ICurrentUserService currentUser, INotificationService notifications)
    : IRequestHandler<ReviewTajweedAssignmentCommand, TeacherAssignmentDto>
{
    public async Task<TeacherAssignmentDto> Handle(ReviewTajweedAssignmentCommand r, CancellationToken ct)
    {
        var teacherId = currentUser.GetUserId();
        var a = await db.TajweedAssignments.Include(x => x.Homework).Include(x => x.Student)
            .FirstOrDefaultAsync(x => x.Id == r.AssignmentId && x.Homework.TeacherId == teacherId, ct)
            ?? throw new KeyNotFoundException("Homework not found.");

        var oldAudio = a.FeedbackAudioFileId;
        if (r.Audio is not null)
        {
            var file = TajweedRules.NewFile(r.Audio, teacherId);
            db.TajweedFiles.Add(file);
            a.FeedbackAudioFileId = file.Id;
        }
        a.Feedback = string.IsNullOrWhiteSpace(r.Feedback) ? null : r.Feedback.Trim();
        a.Rating = r.Rating;
        a.Status = TajweedAssignmentStatus.Reviewed;
        a.ReviewedAt = DateTime.UtcNow;

        await notifications.NotifyAsync(a.StudentId, "tajweed.reviewed", $"Your teacher reviewed \"{a.Homework.Title}\"",
            a.Feedback ?? "Open Quran with Tajweed to hear the feedback.", ct);
        await db.SaveChangesAsync(ct);
        if (r.Audio is not null && oldAudio is Guid old)
            await TajweedRules.DeleteFilesAsync(db, new[] { old }, ct);

        if (r.MoveOn) await MoveOnAsync(a.StudentId, teacherId, a.Homework, ct);

        return new TeacherAssignmentDto(a.Id, a.StudentId, a.Student.FirstName + " " + a.Student.LastName, a.Status,
            a.PracticeCount, a.PractisedAt, a.StudentAudioFileId, a.SubmittedAt, a.Feedback, a.Rating, a.FeedbackAudioFileId, a.ReviewedAt);
    }

    /// <summary>Next Qaida page (into the next lesson, then on to Al-Fatiha), or the next ayah (then the next surah).</summary>
    private async Task MoveOnAsync(Guid studentId, Guid teacherId, TajweedHomework hw, CancellationToken ct)
    {
        var pos = await db.TajweedPositions.AsNoTracking().FirstOrDefaultAsync(p => p.UserId == studentId, ct);
        var surah = pos?.SurahNumber ?? 1;
        var ayah = pos?.AyahNumber ?? 1;

        if (hw.Track == TajweedTrack.Qaida)
        {
            var lessons = await db.QaidaLessons.AsNoTracking().OrderBy(l => l.Number).ToListAsync(ct);
            var nextPage = (hw.PageTo ?? 0) + 1;
            var lesson = lessons.FirstOrDefault(l => l.StartPage <= nextPage && l.EndPage >= nextPage && l.Number >= (hw.QaidaLessonNumber ?? 1));
            if (lesson is not null)
            {
                await TajweedRules.SavePositionAsync(db, studentId, teacherId, TajweedTrack.Qaida, lesson.Number, nextPage, surah, ayah, ct);
                return;
            }
            var later = lessons.FirstOrDefault(l => l.Number > (hw.QaidaLessonNumber ?? 0));
            if (later is not null)
                await TajweedRules.SavePositionAsync(db, studentId, teacherId, TajweedTrack.Qaida, later.Number, later.StartPage, surah, ayah, ct);
            else
                await TajweedRules.SavePositionAsync(db, studentId, teacherId, TajweedTrack.Quran,
                    pos?.QaidaLessonNumber ?? 1, pos?.QaidaPage ?? 1, 1, 1, ct);
            return;
        }

        var s = hw.SurahNumber ?? 1;
        var count = await db.QuranSurahs.AsNoTracking().Where(x => x.Number == s).Select(x => x.VerseCount).FirstAsync(ct);
        var (ns, na) = (hw.AyahTo ?? 0) < count ? (s, (hw.AyahTo ?? 0) + 1) : (s < 114 ? s + 1 : 114, 1);
        var lessonNo = pos?.QaidaLessonNumber ?? 1;
        // SavePosition checks the Qaida lesson only on the Qaida track, so a missing lesson list is fine here.
        await TajweedRules.SavePositionAsync(db, studentId, teacherId, TajweedTrack.Quran, lessonNo, pos?.QaidaPage ?? 1, ns, na, ct);
    }
}
