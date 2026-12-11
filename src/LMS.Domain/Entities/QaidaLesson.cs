namespace LMS.Domain.Entities;

/// <summary>
/// One lesson (takhti) of the Noorani Qaida, as a page range of the uploaded Qaida PDF.
/// Entered by an admin to match the edition that was uploaded; nothing is hard-coded.
/// </summary>
public class QaidaLesson
{
    public int Id { get; set; }
    public int Number { get; set; }
    public string Title { get; set; } = string.Empty;
    public string? TitleUr { get; set; }
    public int StartPage { get; set; }
    public int EndPage { get; set; }
}
