using LMS.Domain.Enums;

namespace LMS.Domain.Entities;

/// <summary>One student's copy of a <see cref="TajweedHomework"/>: practice, their recording, and the teacher's review.</summary>
public class TajweedAssignment
{
    public int Id { get; set; }
    public int HomeworkId { get; set; }
    public Guid StudentId { get; set; }
    public TajweedAssignmentStatus Status { get; set; }

    public int PracticeCount { get; set; }
    public DateTime? PractisedAt { get; set; }

    public Guid? StudentAudioFileId { get; set; }
    public DateTime? SubmittedAt { get; set; }

    public string? Feedback { get; set; }
    /// <summary>1 = needs more practice, 2 = good, 3 = excellent.</summary>
    public int? Rating { get; set; }
    public Guid? FeedbackAudioFileId { get; set; }
    public DateTime? ReviewedAt { get; set; }

    public TajweedHomework Homework { get; set; } = null!;
    public User Student { get; set; } = null!;
}
