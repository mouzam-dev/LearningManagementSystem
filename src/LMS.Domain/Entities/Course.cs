namespace LMS.Domain.Entities;

public class Course
{
    public Guid Id { get; set; }
    public string Title { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public string Category { get; set; } = string.Empty;
    public string? ThumbnailUrl { get; set; }
    public Guid TeacherId { get; set; }
    public int? MaxStudents { get; set; }
    public bool IsPublished { get; set; }

    // Archived courses don't show in the student catalog and don't accept new
    // enrollments, but existing enrollments + progress are preserved. Soft-
    // hidden so teachers can revive an old course without losing its data.
    public bool IsArchived { get; set; }
    public DateTime? ArchivedAt { get; set; }

    // Tenancy. Denormalized from the owning teacher so OrgAdmins can scope
    // moderation queries to their own org without a join through Users.
    // Stamped at create and re-stamped on TransferUserCommand. Nullable to
    // allow platform-level (SuperAdmin-owned) courses.
    public Guid? OrganizationId { get; set; }
    public Guid? BranchId { get; set; }

    // Set when the course mirrors a YouTube playlist; its new videos are synced in as lessons.
    public string? YouTubePlaylistId { get; set; }

    public DateTime CreatedAt { get; set; }
    public DateTime UpdatedAt { get; set; }

    public User Teacher { get; set; } = null!;
    public Organization? Organization { get; set; }
    public Branch? Branch { get; set; }
    public ICollection<Module> Modules { get; set; } = new List<Module>();
    public ICollection<Enrollment> Enrollments { get; set; } = new List<Enrollment>();
    public ICollection<Assessment> Assessments { get; set; } = new List<Assessment>();
    public ICollection<Certificate> Certificates { get; set; } = new List<Certificate>();
    public ICollection<CourseCoInstructor> CoInstructors { get; set; } = new List<CourseCoInstructor>();
}
