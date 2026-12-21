using LMS.Domain.Entities;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace LMS.Infrastructure.Persistence.Configurations;

public class LessonConfiguration : IEntityTypeConfiguration<Lesson>
{
    public void Configure(EntityTypeBuilder<Lesson> e)
    {
        e.ToTable("Lessons");
        e.HasKey(x => x.Id);

        e.Property(x => x.Title).IsRequired().HasMaxLength(200);
        e.Property(x => x.Type).IsRequired().HasMaxLength(20);
        e.Property(x => x.Content).HasColumnType("text");
        e.Property(x => x.CreatedAt).HasDefaultValueSql("now() at time zone 'utc'");
        e.Property(x => x.UpdatedAt).HasDefaultValueSql("now() at time zone 'utc'");

        e.HasOne(x => x.Module)
            .WithMany(m => m.Lessons)
            .HasForeignKey(x => x.ModuleId)
            .OnDelete(DeleteBehavior.Cascade);

        e.HasIndex(x => new { x.ModuleId, x.Order });

        e.Property(x => x.YouTubeVideoId).HasMaxLength(20);
        e.HasIndex(x => new { x.ModuleId, x.YouTubeVideoId }).IsUnique();
    }
}
