namespace LMS.Domain.Entities;

/// <summary>
/// A file kept in the database: teacher and student recitations, and the Noorani Qaida PDF.
/// Stored here rather than on disk because the Fly.io machine has no persistent volume,
/// so anything written to wwwroot is lost on the next deploy.
/// </summary>
public class TajweedFile
{
    public Guid Id { get; set; }
    public Guid OwnerId { get; set; }
    public string ContentType { get; set; } = string.Empty;
    public int SizeBytes { get; set; }
    public byte[] Data { get; set; } = Array.Empty<byte>();
    public DateTime CreatedAt { get; set; }
}
