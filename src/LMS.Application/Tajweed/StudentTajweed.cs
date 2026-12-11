using FluentValidation;
using LMS.Application.Common;
using LMS.Domain.Entities;
using LMS.Domain.Enums;
using MediatR;
using Microsoft.EntityFrameworkCore;

namespace LMS.Application.Tajweed;

public record StudentHomeworkDto(
    int AssignmentId, int HomeworkId, string Title, string? Instructions, TajweedTrack Track,
    int? QaidaLessonNumber, int? PageFrom, int? PageTo,
    int? SurahNumber, string? SurahName, int? AyahFrom, int? AyahTo,
    DateOnly DueDate, DateTime CreatedAt, string TeacherName, Guid? TeacherAudioFileId,
    TajweedAssignmentStatus Status, int PracticeCount, DateTime? PractisedAt,
    Guid? StudentAudioFileId, DateTime? SubmittedAt,
    string? Feedback, int? Rating, Guid? FeedbackAudioFileId, DateTime? ReviewedAt);

public record StudentTajweedOverviewDto(TajweedPositionDto Position, int PendingHomework, int ReviewedUnseen);

internal static class StudentHomeworkProjection
{
    public static IQueryable<StudentHomeworkDto> Project(IQueryable<TajweedAssignment> q, IApplicationDbContext db) =>
        q.Select(a => new StudentHomeworkDto(
            a.Id, a.HomeworkId, a.Homework.Title, a.Homework.Instructions, a.Homework.Track,
            a.Homework.QaidaLessonNumber, a.Homework.PageFrom, a.Homework.PageTo,
            a.Homework.SurahNumber,
            db.QuranSurahs.Where(s => s.Number == a.Homework.SurahNumber).Select(s => s.NameTransliterated).FirstOrDefault(),
            a.Homework.AyahFrom, a.Homework.AyahTo,
            a.Homework.DueDate, a.Homework.CreatedAt,
            a.Homework.Teacher.FirstName + " " + a.Homework.Teacher.LastName,
            a.Homework.AudioFileId,
            a.Status, a.PracticeCount, a.PractisedAt, a.StudentAudioFileId, a.SubmittedAt,
            a.Feedback, a.Rating, a.FeedbackAudioFileId, a.ReviewedAt));
}

// ---- Overview & position -------------------------------------------------------------------

public record GetMyTajweedOverviewQuery : IRequest<StudentTajweedOverviewDto>;

public class GetMyTajweedOverviewQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetMyTajweedOverviewQuery, StudentTajweedOverviewDto>
{
    public async Task<StudentTajweedOverviewDto> Handle(GetMyTajweedOverviewQuery request, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        var pos = await db.TajweedPositions.AsNoTracking().FirstOrDefaultAsync(p => p.UserId == userId, ct);
        var mine = db.TajweedAssignments.AsNoTracking().Where(a => a.StudentId == userId);
        var pending = await mine.CountAsync(a =>
            a.Status == TajweedAssignmentStatus.Assigned || a.Status == TajweedAssignmentStatus.Practised, ct);
        var weekAgo = DateTime.UtcNow.AddDays(-7);
        var reviewed = await mine.CountAsync(a => a.Status == TajweedAssignmentStatus.Reviewed && a.ReviewedAt > weekAgo, ct);
        return new StudentTajweedOverviewDto(TajweedRules.ToDto(pos), pending, reviewed);
    }
}

public record SaveMyTajweedPositionCommand(TajweedTrack Track, int QaidaLessonNumber, int QaidaPage, int SurahNumber, int AyahNumber)
    : IRequest<TajweedPositionDto>;

public class SaveMyTajweedPositionCommandValidator : AbstractValidator<SaveMyTajweedPositionCommand>
{
    public SaveMyTajweedPositionCommandValidator()
    {
        RuleFor(x => x.Track).IsInEnum();
        RuleFor(x => x.QaidaLessonNumber).InclusiveBetween(1, 100);
        RuleFor(x => x.QaidaPage).InclusiveBetween(1, 500);
        RuleFor(x => x.SurahNumber).InclusiveBetween(1, 114);
        RuleFor(x => x.AyahNumber).InclusiveBetween(1, 286);
    }
}

public class SaveMyTajweedPositionCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<SaveMyTajweedPositionCommand, TajweedPositionDto>
{
    public Task<TajweedPositionDto> Handle(SaveMyTajweedPositionCommand r, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        return TajweedRules.SavePositionAsync(db, userId, userId, r.Track, r.QaidaLessonNumber, r.QaidaPage, r.SurahNumber, r.AyahNumber, ct);
    }
}

// ---- Homework ------------------------------------------------------------------------------

/// <summary>My homework, newest due date first. PendingOnly = not yet sent for review.</summary>
public record GetMyTajweedHomeworkQuery(bool PendingOnly, int Page = 1, int PageSize = 20) : IRequest<PagedResult<StudentHomeworkDto>>;

public class GetMyTajweedHomeworkQueryValidator : AbstractValidator<GetMyTajweedHomeworkQuery>
{
    public GetMyTajweedHomeworkQueryValidator()
    {
        RuleFor(x => x.Page).GreaterThanOrEqualTo(1);
        RuleFor(x => x.PageSize).InclusiveBetween(1, 50);
    }
}

public class GetMyTajweedHomeworkQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetMyTajweedHomeworkQuery, PagedResult<StudentHomeworkDto>>
{
    public async Task<PagedResult<StudentHomeworkDto>> Handle(GetMyTajweedHomeworkQuery r, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        var q = db.TajweedAssignments.AsNoTracking().Where(a => a.StudentId == userId);
        if (r.PendingOnly)
            q = q.Where(a => a.Status == TajweedAssignmentStatus.Assigned || a.Status == TajweedAssignmentStatus.Practised);

        var total = await q.CountAsync(ct);
        var items = await StudentHomeworkProjection.Project(
                q.OrderByDescending(a => a.Homework.DueDate).ThenByDescending(a => a.Homework.CreatedAt)
                 .Skip((r.Page - 1) * r.PageSize).Take(r.PageSize), db)
            .ToListAsync(ct);
        return new PagedResult<StudentHomeworkDto> { Items = items, Page = r.Page, PageSize = r.PageSize, TotalCount = total };
    }
}

/// <summary>The student listened and repeated: counts a practice and marks the homework practised.</summary>
public record MarkTajweedPractisedCommand(int AssignmentId) : IRequest<StudentHomeworkDto>;

public class MarkTajweedPractisedCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<MarkTajweedPractisedCommand, StudentHomeworkDto>
{
    public async Task<StudentHomeworkDto> Handle(MarkTajweedPractisedCommand r, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        var a = await db.TajweedAssignments.FirstOrDefaultAsync(x => x.Id == r.AssignmentId && x.StudentId == userId, ct)
            ?? throw new KeyNotFoundException("Homework not found.");
        a.PracticeCount++;
        a.PractisedAt = DateTime.UtcNow;
        if (a.Status == TajweedAssignmentStatus.Assigned) a.Status = TajweedAssignmentStatus.Practised;
        await db.SaveChangesAsync(ct);
        return await StudentHomeworkProjection.Project(db.TajweedAssignments.AsNoTracking().Where(x => x.Id == a.Id), db).FirstAsync(ct);
    }
}

/// <summary>The student's own recitation for the teacher to check. Replaces an earlier one until it is reviewed.</summary>
public record SubmitTajweedRecordingCommand(int AssignmentId, UploadedFile Audio) : IRequest<StudentHomeworkDto>;

public class SubmitTajweedRecordingCommandValidator : AbstractValidator<SubmitTajweedRecordingCommand>
{
    public SubmitTajweedRecordingCommandValidator()
    {
        RuleFor(x => x.Audio).Must(f => f.Data.Length <= TajweedRules.MaxAudioBytes).WithMessage("The recording is larger than 10 MB.")
            .Must(TajweedRules.IsAudio).WithMessage("The file is not a supported audio recording.");
    }
}

public class SubmitTajweedRecordingCommandHandler(
    IApplicationDbContext db, ICurrentUserService currentUser, INotificationService notifications)
    : IRequestHandler<SubmitTajweedRecordingCommand, StudentHomeworkDto>
{
    public async Task<StudentHomeworkDto> Handle(SubmitTajweedRecordingCommand r, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        var a = await db.TajweedAssignments.Include(x => x.Homework).Include(x => x.Student)
            .FirstOrDefaultAsync(x => x.Id == r.AssignmentId && x.StudentId == userId, ct)
            ?? throw new KeyNotFoundException("Homework not found.");
        if (a.Status == TajweedAssignmentStatus.Reviewed)
            throw new ValidationException("Your teacher has already reviewed this homework.");

        var oldId = a.StudentAudioFileId;
        var file = TajweedRules.NewFile(r.Audio, userId);
        db.TajweedFiles.Add(file);
        a.StudentAudioFileId = file.Id;
        a.SubmittedAt = DateTime.UtcNow;
        a.Status = TajweedAssignmentStatus.Submitted;

        await notifications.NotifyAsync(a.Homework.TeacherId, "tajweed.submitted",
            $"{a.Student.FirstName} {a.Student.LastName} sent a recitation",
            $"Recording for \"{a.Homework.Title}\" is ready for your review.", ct);
        await db.SaveChangesAsync(ct);
        if (oldId is Guid old) await TajweedRules.DeleteFilesAsync(db, new[] { old }, ct);

        return await StudentHomeworkProjection.Project(db.TajweedAssignments.AsNoTracking().Where(x => x.Id == a.Id), db).FirstAsync(ct);
    }
}
