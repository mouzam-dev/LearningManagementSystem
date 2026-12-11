using LMS.Application.Common;
using LMS.Domain.Entities;
using Microsoft.EntityFrameworkCore;

namespace LMS.Infrastructure.Persistence;

public class ApplicationDbContext : DbContext, IApplicationDbContext
{
    public ApplicationDbContext(DbContextOptions<ApplicationDbContext> options) : base(options)
    {
    }

    public DbSet<User> Users => Set<User>();
    public DbSet<Organization> Organizations => Set<Organization>();
    public DbSet<Branch> Branches => Set<Branch>();
    public DbSet<Permission> Permissions => Set<Permission>();
    public DbSet<RolePermission> RolePermissions => Set<RolePermission>();
    public DbSet<Course> Courses => Set<Course>();
    public DbSet<CourseCoInstructor> CourseCoInstructors => Set<CourseCoInstructor>();
    public DbSet<Module> Modules => Set<Module>();
    public DbSet<Lesson> Lessons => Set<Lesson>();
    public DbSet<Enrollment> Enrollments => Set<Enrollment>();
    public DbSet<LessonProgress> LessonProgress => Set<LessonProgress>();
    public DbSet<Assessment> Assessments => Set<Assessment>();
    public DbSet<Question> Questions => Set<Question>();
    public DbSet<BankQuestion> BankQuestions => Set<BankQuestion>();
    public DbSet<Rubric> Rubrics => Set<Rubric>();
    public DbSet<RubricCriterion> RubricCriteria => Set<RubricCriterion>();
    public DbSet<Submission> Submissions => Set<Submission>();
    public DbSet<Certificate> Certificates => Set<Certificate>();
    public DbSet<Notification> Notifications => Set<Notification>();
    public DbSet<Announcement> Announcements => Set<Announcement>();
    public DbSet<CourseRating> CourseRatings => Set<CourseRating>();
    public DbSet<TeacherRating> TeacherRatings => Set<TeacherRating>();
    public DbSet<UserToken> UserTokens => Set<UserToken>();
    public DbSet<AuditLog> AuditLogs => Set<AuditLog>();
    public DbSet<AttendanceSession> AttendanceSessions => Set<AttendanceSession>();
    public DbSet<AttendanceRecord> AttendanceRecords => Set<AttendanceRecord>();
    public DbSet<LiveSession> LiveSessions => Set<LiveSession>();
    public DbSet<Hadith> Hadiths => Set<Hadith>();
    public DbSet<HadithCollection> HadithCollections => Set<HadithCollection>();
    public DbSet<ArabicUnit> ArabicUnits => Set<ArabicUnit>();
    public DbSet<ArabicLesson> ArabicLessons => Set<ArabicLesson>();
    public DbSet<ArabicDialogueLine> ArabicDialogueLines => Set<ArabicDialogueLine>();
    public DbSet<ArabicVocabItem> ArabicVocabItems => Set<ArabicVocabItem>();
    public DbSet<ArabicQuizQuestion> ArabicQuizQuestions => Set<ArabicQuizQuestion>();
    public DbSet<ArabicProgress> ArabicProgress => Set<ArabicProgress>();
    public DbSet<QuranSurah> QuranSurahs => Set<QuranSurah>();
    public DbSet<QuranVerse> QuranVerses => Set<QuranVerse>();
    public DbSet<TajweedFile> TajweedFiles => Set<TajweedFile>();
    public DbSet<QaidaBook> QaidaBooks => Set<QaidaBook>();
    public DbSet<QaidaLesson> QaidaLessons => Set<QaidaLesson>();
    public DbSet<TajweedPosition> TajweedPositions => Set<TajweedPosition>();
    public DbSet<TajweedHomework> TajweedHomework => Set<TajweedHomework>();
    public DbSet<TajweedAssignment> TajweedAssignments => Set<TajweedAssignment>();
    public DbSet<PageView> PageViews => Set<PageView>();
    public DbSet<DeviceToken> DeviceTokens => Set<DeviceToken>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        base.OnModelCreating(modelBuilder);
        modelBuilder.ApplyConfigurationsFromAssembly(typeof(ApplicationDbContext).Assembly);
    }
}
