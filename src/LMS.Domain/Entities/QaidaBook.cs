namespace LMS.Domain.Entities;

/// <summary>The uploaded Noorani Qaida edition (a single row, Id = 1).</summary>
public class QaidaBook
{
    public int Id { get; set; }
    public string Title { get; set; } = string.Empty;
    /// <summary>Where the edition came from (publisher, link, licence), shown to readers.</summary>
    public string SourceNote { get; set; } = string.Empty;
    public Guid? FileId { get; set; }
    public int PageCount { get; set; }
    public DateTime UpdatedAt { get; set; }

    public TajweedFile? File { get; set; }
}
