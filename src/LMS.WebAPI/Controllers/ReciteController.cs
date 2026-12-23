using System.Net.Http.Headers;
using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace LMS.WebAPI.Controllers;

/// <summary>
/// Recitation checker. The listening is done by the separate service in /recite (Recite:BaseUrl), which only
/// this API can reach; here sound is passed on, never stored. No account is needed: a signed-in person is
/// told apart by their user id, anyone else by the random id their phone sends in X-Device-Id.
/// </summary>
[ApiController]
[AllowAnonymous]
[Route("api/recite")]
public class ReciteController(IHttpClientFactory http, ILogger<ReciteController> logger) : ControllerBase
{
    /// <summary>Whose recitation this is: the signed-in user, else "guest-" and the phone's id, else null.</summary>
    private string? UserId
    {
        get
        {
            var id = User.FindFirstValue(ClaimTypes.NameIdentifier);
            if (!string.IsNullOrEmpty(id)) return id;
            return Guid.TryParse(Request.Headers["X-Device-Id"].ToString(), out var device) ? $"guest-{device:N}" : null;
        }
    }

    /// <summary>The words of a surah, one list per ayah, as the checker counts them.</summary>
    [HttpGet("ayat")]
    public Task<IActionResult> Ayat([FromQuery] int surah, CancellationToken ct) =>
        Forward(HttpMethod.Get, $"ayat?surah={surah}", ct);

    [HttpPost("start")]
    /// <param name="strict">Also stop at doubtful words, not only clear mistakes.</param>
    public Task<IActionResult> Start([FromQuery] int surah, [FromQuery] int word, [FromQuery] bool strict, CancellationToken ct) =>
        UserId is { } user
            ? Forward(HttpMethod.Post, $"start?user={user}&surah={surah}&word={word}&strict={(strict ? 1 : 0)}", ct)
            : Task.FromResult(NoDevice());

    /// <summary>The next piece of sound (16 kHz, 16-bit, mono); answers which words were heard and how.</summary>
    [HttpPost("feed")]
    [RequestSizeLimit(30 * 16000 * 2)]
    public Task<IActionResult> Feed([FromQuery] int id, CancellationToken ct) =>
        UserId is { } user
            ? Forward(HttpMethod.Post, $"feed?user={user}&id={id}", ct)
            : Task.FromResult(NoDevice());

    /// <summary>One try at a Qaida letter or line (16 kHz, 16-bit, mono): same, close, different or nothing, by
    /// the teacher's reading of the mark of `lesson` that starts at `start` seconds.</summary>
    [HttpPost("qaida")]
    [RequestSizeLimit(30 * 16000 * 2)]
    public Task<IActionResult> Qaida([FromQuery] int lesson, [FromQuery] double start, CancellationToken ct) =>
        UserId is { } user
            ? Forward(HttpMethod.Post, $"qaida?user={user}&lesson={lesson}&start={start.ToString(System.Globalization.CultureInfo.InvariantCulture)}", ct)
            : Task.FromResult(NoDevice());

    private IActionResult NoDevice() =>
        BadRequest(new { message = "Sign in, or send this device's id in X-Device-Id." });

    private async Task<IActionResult> Forward(HttpMethod method, string path, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(method, path);
        if (method == HttpMethod.Post)
        {
            request.Content = new StreamContent(Request.Body);
            request.Content.Headers.ContentLength = Request.ContentLength ?? 0;
            request.Content.Headers.ContentType = new MediaTypeHeaderValue("application/octet-stream");
        }
        try
        {
            using var answer = await http.CreateClient("recite").SendAsync(request, ct);
            return new ContentResult
            {
                StatusCode = (int)answer.StatusCode,
                Content = await answer.Content.ReadAsStringAsync(ct),
                ContentType = "application/json; charset=utf-8",
            };
        }
        catch (Exception e) when (e is HttpRequestException || (e is TaskCanceledException && !ct.IsCancellationRequested))
        {
            logger.LogWarning(e, "Recitation checker not reachable");
            return StatusCode(StatusCodes.Status503ServiceUnavailable,
                new { message = "The recitation checker is not available right now. Please try again in a minute." });
        }
    }
}
