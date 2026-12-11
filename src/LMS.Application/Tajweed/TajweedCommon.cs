using LMS.Application.Common;
using LMS.Domain.Constants;
using LMS.Domain.Entities;
using LMS.Domain.Enums;
using Microsoft.EntityFrameworkCore;

namespace LMS.Application.Tajweed;

// ---- DTOs shared by the student, teacher and admin sides -------------------------------------

public record TajweedPositionDto(
    TajweedTrack Track, int QaidaLessonNumber, int QaidaPage, int SurahNumber, int AyahNumber, DateTime? UpdatedAt);

public record QaidaLessonDto(int Number, string Title, string? TitleUr, int StartPage, int EndPage);

public record QaidaBookDto(string Title, string SourceNote, Guid? FileId, int PageCount, DateTime UpdatedAt);

public record QaidaDto(QaidaBookDto? Book, IReadOnlyList<QaidaLessonDto> Lessons);

public record TajweedSurahDto(int Number, string NameAr, string NameEn, string NameTransliterated, int VerseCount);

public record TajweedVerseDto(int VerseNumber, string TextAr, string TextEn, string TextUr);

/// <summary>An uploaded file before it is stored: raw bytes plus the content type the client sent.</summary>
public record UploadedFile(byte[] Data, string ContentType);

// ---- Helpers -------------------------------------------------------------------------------

public static class TajweedRules
{
    public const int MaxAudioBytes = 10 * 1024 * 1024;   // ~40 min of Opus; a homework clip is a few minutes
    public const int MaxPdfBytes = 40 * 1024 * 1024;

    private static readonly HashSet<string> AudioTypes = new(StringComparer.OrdinalIgnoreCase)
    {
        "audio/webm", "audio/ogg", "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac", "audio/mpeg", "audio/mp3",
        "audio/wav", "audio/x-wav", "audio/wave",
    };

    /// <summary>The media type without parameters ("audio/webm;codecs=opus" -> "audio/webm"), lower-cased.</summary>
    public static string BaseType(string? contentType)
        => (contentType ?? string.Empty).Split(';')[0].Trim().ToLowerInvariant();

    /// <summary>
    /// True when the bytes look like a supported audio container. The declared type alone isn't trusted:
    /// files are served back with their stored type, so a mislabeled upload must not get through.
    /// </summary>
    public static bool IsAudio(UploadedFile f)
    {
        if (!AudioTypes.Contains(BaseType(f.ContentType)) || f.Data.Length < 12) return false;
        var d = f.Data;
        return (d[0] == 0x1A && d[1] == 0x45 && d[2] == 0xDF && d[3] == 0xA3)       // WebM / Matroska
            || (d[0] == 'O' && d[1] == 'g' && d[2] == 'g' && d[3] == 'S')            // Ogg
            || (d[4] == 'f' && d[5] == 't' && d[6] == 'y' && d[7] == 'p')            // MP4 / M4A
            || (d[0] == 'I' && d[1] == 'D' && d[2] == '3')                           // MP3 with ID3 tag
            || (d[0] == 0xFF && (d[1] & 0xE0) == 0xE0)                               // MPEG / ADTS AAC frame
            || (d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F'
                && d[8] == 'W' && d[9] == 'A' && d[10] == 'V' && d[11] == 'E');      // WAV
    }

    public static bool IsPdf(UploadedFile f)
        => f.Data.Length > 5 && f.Data[0] == '%' && f.Data[1] == 'P' && f.Data[2] == 'D' && f.Data[3] == 'F';

    public static TajweedFile NewFile(UploadedFile f, Guid ownerId, string? forcedType = null) => new()
    {
        Id = Guid.NewGuid(),
        OwnerId = ownerId,
        ContentType = forcedType ?? BaseType(f.ContentType),
        SizeBytes = f.Data.Length,
        Data = f.Data,
        CreatedAt = DateTime.UtcNow,
    };

    /// <summary>Deletes stored files by id without loading their bytes.</summary>
    public static async Task DeleteFilesAsync(IApplicationDbContext db, IEnumerable<Guid> ids, CancellationToken ct)
    {
        foreach (var id in ids.Distinct())
            db.TajweedFiles.Remove(new TajweedFile { Id = id });
        await db.SaveChangesAsync(ct);
    }

    /// <summary>Active students enrolled in a course the teacher owns or co-teaches.</summary>
    public static IQueryable<User> TeacherStudents(IApplicationDbContext db, Guid teacherId)
    {
        var ids = db.Enrollments
            .Where(e => e.Course.TeacherId == teacherId || e.Course.CoInstructors.Any(ci => ci.UserId == teacherId))
            .Select(e => e.StudentId);
        return db.Users.Where(u => ids.Contains(u.Id) && u.Role == Roles.Student && u.IsActive);
    }

    public static TajweedPositionDto ToDto(TajweedPosition? p) => p is null
        ? new TajweedPositionDto(TajweedTrack.Qaida, 1, 1, 1, 1, null)
        : new TajweedPositionDto(p.Track, p.QaidaLessonNumber, p.QaidaPage, p.SurahNumber, p.AyahNumber, p.UpdatedAt);

    /// <summary>Upserts a student's position after checking it against the Qaida lessons and the surah list.</summary>
    public static async Task<TajweedPositionDto> SavePositionAsync(
        IApplicationDbContext db, Guid studentId, Guid updatedBy,
        TajweedTrack track, int lesson, int page, int surah, int ayah, CancellationToken ct)
    {
        if (track == TajweedTrack.Qaida)
        {
            var l = await db.QaidaLessons.AsNoTracking().FirstOrDefaultAsync(x => x.Number == lesson, ct)
                ?? throw new KeyNotFoundException($"Qaida lesson {lesson} was not found.");
            page = Math.Clamp(page, l.StartPage, l.EndPage);
        }
        var verseCount = await db.QuranSurahs.AsNoTracking().Where(s => s.Number == surah)
            .Select(s => (int?)s.VerseCount).FirstOrDefaultAsync(ct)
            ?? throw new KeyNotFoundException($"Surah {surah} was not found.");
        ayah = Math.Clamp(ayah, 1, verseCount);

        var row = await db.TajweedPositions.FirstOrDefaultAsync(p => p.UserId == studentId, ct);
        if (row is null)
        {
            row = new TajweedPosition { UserId = studentId };
            db.TajweedPositions.Add(row);
        }
        row.Track = track;
        if (track == TajweedTrack.Qaida) { row.QaidaLessonNumber = lesson; row.QaidaPage = page; }
        row.SurahNumber = surah;
        row.AyahNumber = ayah;
        row.UpdatedAt = DateTime.UtcNow;
        row.UpdatedById = updatedBy;
        await db.SaveChangesAsync(ct);
        return ToDto(row);
    }
}
