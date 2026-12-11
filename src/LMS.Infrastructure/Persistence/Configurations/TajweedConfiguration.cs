using LMS.Domain.Entities;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace LMS.Infrastructure.Persistence.Configurations;

// Quran with Tajweed: the Qaida edition and its lessons, each student's position, homework and
// per-student assignments, and the audio/PDF files they point to (kept in the database).

public class TajweedFileConfiguration : IEntityTypeConfiguration<TajweedFile>
{
    public void Configure(EntityTypeBuilder<TajweedFile> e)
    {
        e.ToTable("TajweedFiles");
        e.HasKey(x => x.Id);
        e.Property(x => x.ContentType).HasMaxLength(64).IsRequired();
        e.Property(x => x.Data).IsRequired();
        e.HasIndex(x => x.OwnerId);
    }
}

public class QaidaBookConfiguration : IEntityTypeConfiguration<QaidaBook>
{
    public void Configure(EntityTypeBuilder<QaidaBook> e)
    {
        e.ToTable("QaidaBooks");
        e.HasKey(x => x.Id);
        e.Property(x => x.Id).ValueGeneratedNever();
        e.Property(x => x.Title).HasMaxLength(200).IsRequired();
        e.Property(x => x.SourceNote).HasMaxLength(1000).IsRequired();
        e.HasOne(x => x.File).WithMany().HasForeignKey(x => x.FileId).OnDelete(DeleteBehavior.SetNull);
    }
}

public class QaidaLessonConfiguration : IEntityTypeConfiguration<QaidaLesson>
{
    public void Configure(EntityTypeBuilder<QaidaLesson> e)
    {
        e.ToTable("QaidaLessons");
        e.HasKey(x => x.Id);
        e.Property(x => x.Title).HasMaxLength(200).IsRequired();
        e.Property(x => x.TitleUr).HasMaxLength(200);
        e.HasIndex(x => x.Number).IsUnique();
    }
}

public class TajweedPositionConfiguration : IEntityTypeConfiguration<TajweedPosition>
{
    public void Configure(EntityTypeBuilder<TajweedPosition> e)
    {
        e.ToTable("TajweedPositions");
        e.HasKey(x => x.UserId);
        e.Property(x => x.Track).HasConversion<string>().HasMaxLength(16).IsRequired();
        e.HasOne(x => x.User).WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
    }
}

public class TajweedHomeworkConfiguration : IEntityTypeConfiguration<TajweedHomework>
{
    public void Configure(EntityTypeBuilder<TajweedHomework> e)
    {
        e.ToTable("TajweedHomework");
        e.HasKey(x => x.Id);
        e.Property(x => x.Title).HasMaxLength(200).IsRequired();
        e.Property(x => x.Instructions).HasMaxLength(2000);
        e.Property(x => x.Track).HasConversion<string>().HasMaxLength(16).IsRequired();
        e.HasIndex(x => new { x.TeacherId, x.CreatedAt });
        e.HasOne(x => x.Teacher).WithMany().HasForeignKey(x => x.TeacherId).OnDelete(DeleteBehavior.Cascade);
    }
}

public class TajweedAssignmentConfiguration : IEntityTypeConfiguration<TajweedAssignment>
{
    public void Configure(EntityTypeBuilder<TajweedAssignment> e)
    {
        e.ToTable("TajweedAssignments", t => t.HasCheckConstraint(
            "CK_TajweedAssignments_Rating_Range", "\"Rating\" IS NULL OR \"Rating\" BETWEEN 1 AND 3"));
        e.HasKey(x => x.Id);
        e.Property(x => x.Status).HasConversion<string>().HasMaxLength(16).IsRequired();
        e.Property(x => x.Feedback).HasMaxLength(2000);
        e.HasIndex(x => new { x.HomeworkId, x.StudentId }).IsUnique();
        e.HasIndex(x => new { x.StudentId, x.Status });
        e.HasOne(x => x.Homework).WithMany(h => h.Assignments).HasForeignKey(x => x.HomeworkId).OnDelete(DeleteBehavior.Cascade);
        e.HasOne(x => x.Student).WithMany().HasForeignKey(x => x.StudentId).OnDelete(DeleteBehavior.Cascade);
    }
}
