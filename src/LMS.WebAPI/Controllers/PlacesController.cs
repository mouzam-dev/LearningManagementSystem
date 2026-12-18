using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.Extensions.Caching.Memory;

namespace LMS.WebAPI.Controllers;

/// <summary>
/// Dawa and Jaliyat (community guidance) centres near a place, for the app's map. OpenStreetMap hardly lists
/// them, so they come from Google Places when Places:GoogleApiKey is set. Answers are cached per ~11 km
/// square for a week, which keeps use well inside Google's free monthly allowance.
/// </summary>
[ApiController]
[Route("api/places")]
public class PlacesController(IHttpClientFactory http, IMemoryCache cache, IConfiguration config, ILogger<PlacesController> logger)
    : ControllerBase
{
    public record Place(string Id, string Name, string Address, double Lat, double Lng);

    private static readonly string[] Searches = ["مكتب توعية الجاليات", "مكتب الدعوة والإرشاد", "Islamic Dawah center"];

    [HttpGet("dawa")]
    [EnableRateLimiting("pageviews")]
    public async Task<IActionResult> Dawa([FromQuery] double lat, [FromQuery] double lng, CancellationToken ct)
    {
        if (lat is < -90 or > 90 || lng is < -180 or > 180) return BadRequest(new { message = "Bad location." });
        var key = config["Places:GoogleApiKey"];
        if (string.IsNullOrWhiteSpace(key)) return Ok(Array.Empty<Place>());

        // Rounded to 0.1 degree: nearby people share one answer, and no exact location is kept.
        double cellLat = Math.Round(lat, 1), cellLng = Math.Round(lng, 1);
        var cacheKey = $"dawa:{cellLat}:{cellLng}";
        if (cache.TryGetValue(cacheKey, out Place[]? known)) return Ok(known);
        var places = new Dictionary<string, Place>();
        var complete = true;
        foreach (var text in Searches)
        {
            var hits = await Search(key, text, cellLat, cellLng, ct);
            if (hits is null) complete = false;
            foreach (var p in hits ?? []) places.TryAdd(p.Id, p);
        }
        var found = places.Values.ToArray();
        if (complete) cache.Set(cacheKey, found, TimeSpan.FromDays(7)); // a failed search is tried again next time
        return Ok(found);
    }

    /// <summary>Null when Google could not be asked.</summary>
    private async Task<List<Place>?> Search(string key, string text, double lat, double lng, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, "https://places.googleapis.com/v1/places:searchText")
        {
            Content = JsonContent.Create(new
            {
                textQuery = text,
                maxResultCount = 20,
                locationBias = new { circle = new { center = new { latitude = lat, longitude = lng }, radius = 30000.0 } },
            }),
        };
        request.Headers.Add("X-Goog-Api-Key", key);
        request.Headers.Add("X-Goog-FieldMask", "places.id,places.displayName,places.formattedAddress,places.location");
        try
        {
            using var answer = await http.CreateClient().SendAsync(request, ct);
            if (!answer.IsSuccessStatusCode)
            {
                logger.LogWarning("Google Places answered {Status}", (int)answer.StatusCode);
                return null;
            }
            using var doc = JsonDocument.Parse(await answer.Content.ReadAsStringAsync(ct));
            if (!doc.RootElement.TryGetProperty("places", out var list)) return [];
            return list.EnumerateArray().Select(p => new Place(
                p.GetProperty("id").GetString()!,
                p.TryGetProperty("displayName", out var n) ? n.GetProperty("text").GetString() ?? "" : "",
                p.TryGetProperty("formattedAddress", out var a) ? a.GetString() ?? "" : "",
                p.GetProperty("location").GetProperty("latitude").GetDouble(),
                p.GetProperty("location").GetProperty("longitude").GetDouble())).ToList();
        }
        catch (Exception e) when (e is HttpRequestException || (e is TaskCanceledException && !ct.IsCancellationRequested))
        {
            logger.LogWarning(e, "Google Places not reachable");
            return null;
        }
    }
}
