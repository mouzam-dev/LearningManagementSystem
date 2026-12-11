using FluentValidation;
using LMS.Application.Common;
using LMS.Domain.Entities;
using MediatR;
using Microsoft.EntityFrameworkCore;

namespace LMS.Application.Tajweed;

// ---- Reading content (any signed-in user) -----------------------------------------------------

/// <summary>The uploaded Noorani Qaida edition and its lessons (no book yet = Book is null).</summary>
public record GetQaidaQuery : IRequest<QaidaDto>;

public class GetQaidaQueryHandler(IApplicationDbContext db) : IRequestHandler<GetQaidaQuery, QaidaDto>
{
    public async Task<QaidaDto> Handle(GetQaidaQuery request, CancellationToken ct)
    {
        var book = await db.QaidaBooks.AsNoTracking()
            .Select(b => new QaidaBookDto(b.Title, b.SourceNote, b.FileId, b.PageCount, b.UpdatedAt))
            .FirstOrDefaultAsync(ct);
        var lessons = await db.QaidaLessons.AsNoTracking().OrderBy(l => l.Number)
            .Select(l => new QaidaLessonDto(l.Number, l.Title, l.TitleUr, l.StartPage, l.EndPage))
            .ToListAsync(ct);
        return new QaidaDto(book, lessons);
    }
}

public record GetTajweedSurahsQuery : IRequest<IReadOnlyList<TajweedSurahDto>>;

public class GetTajweedSurahsQueryHandler(IApplicationDbContext db)
    : IRequestHandler<GetTajweedSurahsQuery, IReadOnlyList<TajweedSurahDto>>
{
    public async Task<IReadOnlyList<TajweedSurahDto>> Handle(GetTajweedSurahsQuery request, CancellationToken ct)
        => await db.QuranSurahs.AsNoTracking().OrderBy(s => s.Number)
            .Select(s => new TajweedSurahDto(s.Number, s.NameAr, s.NameEn, s.NameTransliterated, s.VerseCount))
            .ToListAsync(ct);
}

/// <summary>Ayat of one surah from our own seeded Uthmani text (whole surah when no range is given).</summary>
public record GetTajweedVersesQuery(int Surah, int? From, int? To) : IRequest<IReadOnlyList<TajweedVerseDto>>;

public class GetTajweedVersesQueryValidator : AbstractValidator<GetTajweedVersesQuery>
{
    public GetTajweedVersesQueryValidator()
    {
        RuleFor(x => x.Surah).InclusiveBetween(1, 114);
        RuleFor(x => x.From).GreaterThanOrEqualTo(1).When(x => x.From.HasValue);
        RuleFor(x => x.To).GreaterThanOrEqualTo(x => x.From ?? 1).When(x => x.To.HasValue);
    }
}

public class GetTajweedVersesQueryHandler(IApplicationDbContext db)
    : IRequestHandler<GetTajweedVersesQuery, IReadOnlyList<TajweedVerseDto>>
{
    public async Task<IReadOnlyList<TajweedVerseDto>> Handle(GetTajweedVersesQuery r, CancellationToken ct)
    {
        var from = r.From ?? 1;
        var to = r.To ?? 300;
        return await db.QuranVerses.AsNoTracking()
            .Where(v => v.SurahNumber == r.Surah && v.VerseNumber >= from && v.VerseNumber <= to)
            .OrderBy(v => v.VerseNumber)
            .Select(v => new TajweedVerseDto(v.VerseNumber, v.TextAr, v.TextEn, v.TextUr))
            .ToListAsync(ct);
    }
}

// ---- Files ----------------------------------------------------------------------------------

public record TajweedFileDto(byte[] Data, string ContentType);

/// <summary>
/// A stored recitation or the Qaida PDF, if the caller may hear/see it: the Qaida PDF is open to every
/// signed-in user; a recording only to its owner, the homework's teacher, and the student it was given to.
/// Returns null when the file doesn't exist or the caller may not have it (the API answers 404 either way).
/// </summary>
public record GetTajweedFileQuery(Guid FileId) : IRequest<TajweedFileDto?>;

public class GetTajweedFileQueryHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<GetTajweedFileQuery, TajweedFileDto?>
{
    public async Task<TajweedFileDto?> Handle(GetTajweedFileQuery r, CancellationToken ct)
    {
        var userId = currentUser.GetUserId();
        var id = r.FileId;

        var meta = await db.TajweedFiles.AsNoTracking().Where(f => f.Id == id)
            .Select(f => new { f.OwnerId }).FirstOrDefaultAsync(ct);
        if (meta is null) return null;

        var allowed = meta.OwnerId == userId
            || await db.QaidaBooks.AnyAsync(b => b.FileId == id, ct)
            // Teacher's homework recitation: the students it was given to.
            || await db.TajweedAssignments.AnyAsync(a => a.StudentId == userId && a.Homework.AudioFileId == id, ct)
            // A student's recording or the teacher's spoken feedback: that student and the homework's teacher.
            || await db.TajweedAssignments.AnyAsync(a =>
                (a.StudentAudioFileId == id || a.FeedbackAudioFileId == id)
                && (a.StudentId == userId || a.Homework.TeacherId == userId), ct);
        if (!allowed) return null;

        return await db.TajweedFiles.AsNoTracking().Where(f => f.Id == id)
            .Select(f => new TajweedFileDto(f.Data, f.ContentType)).FirstAsync(ct);
    }
}

// ---- Admin: the Qaida edition and its lessons (SuperAdmin) -------------------------------------

public record UploadQaidaBookCommand(string Title, string SourceNote, int PageCount, UploadedFile File) : IRequest<QaidaBookDto>;

public class UploadQaidaBookCommandValidator : AbstractValidator<UploadQaidaBookCommand>
{
    public UploadQaidaBookCommandValidator()
    {
        RuleFor(x => x.Title).NotEmpty().MaximumLength(200);
        RuleFor(x => x.SourceNote).NotEmpty().WithMessage("Say where this edition comes from.").MaximumLength(1000);
        RuleFor(x => x.PageCount).InclusiveBetween(1, 500);
        RuleFor(x => x.File).Must(f => f.Data.Length <= TajweedRules.MaxPdfBytes).WithMessage("The PDF is larger than 40 MB.")
            .Must(TajweedRules.IsPdf).WithMessage("The file is not a PDF.");
    }
}

public class UploadQaidaBookCommandHandler(IApplicationDbContext db, ICurrentUserService currentUser)
    : IRequestHandler<UploadQaidaBookCommand, QaidaBookDto>
{
    public async Task<QaidaBookDto> Handle(UploadQaidaBookCommand r, CancellationToken ct)
    {
        var file = TajweedRules.NewFile(r.File, currentUser.GetUserId(), "application/pdf");
        db.TajweedFiles.Add(file);

        var book = await db.QaidaBooks.FirstOrDefaultAsync(ct);
        var oldFileId = book?.FileId;
        if (book is null)
        {
            book = new QaidaBook { Id = 1 };
            db.QaidaBooks.Add(book);
        }
        book.Title = r.Title.Trim();
        book.SourceNote = r.SourceNote.Trim();
        book.PageCount = r.PageCount;
        book.FileId = file.Id;
        book.UpdatedAt = DateTime.UtcNow;

        await db.SaveChangesAsync(ct);
        if (oldFileId is Guid old)
            await TajweedRules.DeleteFilesAsync(db, new[] { old }, ct);
        return new QaidaBookDto(book.Title, book.SourceNote, book.FileId, book.PageCount, book.UpdatedAt);
    }
}

/// <summary>Replaces the whole lesson list (the admin edits it as one table).</summary>
public record SaveQaidaLessonsCommand(IReadOnlyList<QaidaLessonDto> Lessons) : IRequest<IReadOnlyList<QaidaLessonDto>>;

public class SaveQaidaLessonsCommandValidator : AbstractValidator<SaveQaidaLessonsCommand>
{
    public SaveQaidaLessonsCommandValidator()
    {
        RuleFor(x => x.Lessons).NotNull().Must(l => l.Count <= 100)
            .Must(l => l.Select(x => x.Number).Distinct().Count() == l.Count).WithMessage("Lesson numbers must be unique.");
        RuleForEach(x => x.Lessons).ChildRules(l =>
        {
            l.RuleFor(x => x.Number).InclusiveBetween(1, 100);
            l.RuleFor(x => x.Title).NotEmpty().MaximumLength(200);
            l.RuleFor(x => x.TitleUr).MaximumLength(200);
            l.RuleFor(x => x.StartPage).GreaterThanOrEqualTo(1);
            l.RuleFor(x => x.EndPage).GreaterThanOrEqualTo(x => x.StartPage).WithMessage("End page is before start page.");
        });
    }
}

public class SaveQaidaLessonsCommandHandler(IApplicationDbContext db)
    : IRequestHandler<SaveQaidaLessonsCommand, IReadOnlyList<QaidaLessonDto>>
{
    public async Task<IReadOnlyList<QaidaLessonDto>> Handle(SaveQaidaLessonsCommand r, CancellationToken ct)
    {
        var pageCount = await db.QaidaBooks.Select(b => (int?)b.PageCount).FirstOrDefaultAsync(ct);
        if (pageCount is int pc && r.Lessons.Any(l => l.EndPage > pc))
            throw new ValidationException($"The Qaida PDF has {pc} pages; a lesson ends after that.");

        var existing = await db.QaidaLessons.ToListAsync(ct);
        var byNumber = existing.ToDictionary(l => l.Number);
        foreach (var l in r.Lessons)
        {
            if (!byNumber.TryGetValue(l.Number, out var row))
            {
                row = new QaidaLesson { Number = l.Number };
                db.QaidaLessons.Add(row);
            }
            row.Title = l.Title.Trim();
            row.TitleUr = string.IsNullOrWhiteSpace(l.TitleUr) ? null : l.TitleUr.Trim();
            row.StartPage = l.StartPage;
            row.EndPage = l.EndPage;
        }
        var keep = r.Lessons.Select(l => l.Number).ToHashSet();
        db.QaidaLessons.RemoveRange(existing.Where(l => !keep.Contains(l.Number)));
        await db.SaveChangesAsync(ct);

        return r.Lessons.OrderBy(l => l.Number).ToList();
    }
}
