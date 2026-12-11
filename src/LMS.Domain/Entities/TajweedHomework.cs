using LMS.Domain.Enums;

namespace LMS.Domain.Entities;

/// <summary>
/// A day's Tajweed homework: a Qaida page range or a range of ayat, with the teacher's own
/// recitation to listen to and repeat. Given to one or more students through <see cref="TajweedAssignment"/>.
/// </summary>
public class TajweedHomework
{
    public int Id { get; set; }
    public Guid TeacherId { get; set; }
    public string Title { get; set; } = string.Empty;
    public string? Instructions { get; set; }
    public TajweedTrack Track { get; set; }

    public int? QaidaLessonNumber { get; set; }
    public int? PageFrom { get; set; }
    public int? PageTo { get; set; }

    public int? SurahNumber { get; set; }
    public int? AyahFrom { get; set; }
    public int? AyahTo { get; set; }

    public Guid? AudioFileId { get; set; }
    public DateOnly DueDate { get; set; }
    public DateTime CreatedAt { get; set; }

    public User Teacher { get; set; } = null!;
    public ICollection<TajweedAssignment> Assignments { get; set; } = new List<TajweedAssignment>();
}
