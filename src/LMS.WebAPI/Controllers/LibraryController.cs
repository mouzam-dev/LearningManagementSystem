using LMS.WebAPI.Services.Library;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;

namespace LMS.WebAPI.Controllers;

/// <summary>
/// Library search over our own Qur'an and hadith tables. Free, open to everyone
/// (rate limited per address); nothing is sent to any outside service.
/// </summary>
[ApiController]
[AllowAnonymous]
[EnableRateLimiting("library-search")]
[Route("api/library")]
public class LibraryController(LibrarySearchService search, LibraryAiService ai) : ControllerBase
{
    [HttpGet("search")]
    public async Task<ActionResult<LibraryResults>> Search([FromQuery] string q, [FromQuery] string scope = "all",
        [FromQuery] string? collection = null, [FromQuery] int page = 1, CancellationToken ct = default)
    {
        q = (q ?? "").Trim();
        if (q.Length is < 2 or > 200) return ValidationProblem(Problem("q", "Type 2 to 200 characters to search."));
        if (scope is not ("all" or "quran" or "hadith")) return ValidationProblem(Problem("scope", "Scope must be all, quran or hadith."));
        page = Math.Clamp(page, 1, 50);
        const int size = 20;
        return Ok(await search.SearchAsync(q, scope, collection, size, size, (page - 1) * size, ct));
    }

    /// <summary>
    /// Live translate: the Qur'an verse a heard khutbah line is reciting, so the app can show its real
    /// translation. 204 when the line is not an ayah. Own limit: a mosque's phones share one address.
    /// </summary>
    [HttpGet("ayah")]
    [EnableRateLimiting("ayah-match")]
    public async Task<ActionResult<QuranHit>> Ayah([FromQuery] string text, CancellationToken ct = default)
    {
        text = (text ?? "").Trim();
        if (text.Length is < 2 or > 400) return ValidationProblem(Problem("text", "Send 2 to 400 characters."));
        return await search.MatchAyahAsync(text, ct) is { } hit ? Ok(hit) : NoContent();
    }

    /// <summary>AI (Claude) answer citing only our own verses and hadith. Local only: 404 unless switched on.</summary>
    [HttpGet("ask")]
    public async Task<ActionResult<AiResult>> Ask([FromQuery] string q, CancellationToken ct = default)
    {
        if (!ai.Enabled) return NotFound();
        q = (q ?? "").Trim();
        if (q.Length is < 2 or > 300) return ValidationProblem(Problem("q", "Type 2 to 300 characters to ask."));
        try { return Ok(await ai.AskAsync(q, ct)); }
        catch (AiUnavailableException e) { return StatusCode(503, new { message = e.Message }); }
    }

    private static ValidationProblemDetails Problem(string field, string message) =>
        new(new Dictionary<string, string[]> { [field] = [message] });
}
