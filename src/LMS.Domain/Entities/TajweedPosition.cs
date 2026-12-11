using LMS.Domain.Enums;

namespace LMS.Domain.Entities;

/// <summary>
/// Where a student stopped on the Quran with Tajweed path, so they resume there.
/// Saved by the student's reader as they move, and by the teacher when they move a student on.
/// </summary>
public class TajweedPosition
{
    public Guid UserId { get; set; }
    public TajweedTrack Track { get; set; }
    public int QaidaLessonNumber { get; set; } = 1;
    public int QaidaPage { get; set; } = 1;
    public int SurahNumber { get; set; } = 1;
    public int AyahNumber { get; set; } = 1;
    public DateTime UpdatedAt { get; set; }
    public Guid? UpdatedById { get; set; }

    public User User { get; set; } = null!;
}
