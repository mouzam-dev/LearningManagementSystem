using LMS.WebAPI.Services.Library;
using Xunit;

namespace LMS.Tests;

public class LibrarySearchTests
{
    [Fact]
    public void English_words_get_translation_synonyms_and_lose_accents()
    {
        var (en, ar) = LibrarySearchService.BuildQueries("How to perform Salah in Ramaḍān", all: true);
        Assert.Equal("how & to & (salah | prayer | salat) & in & ramadan", en); // "perform" is question filler
        Assert.Equal("", ar);
        Assert.Equal("how | to | (salah | prayer | salat) | in | ramadan", LibrarySearchService.BuildQueries("How to perform Salah in Ramaḍān", false).English);
        // a query made only of filler words is still searched as typed
        Assert.Equal("perform", LibrarySearchService.BuildQueries("perform", all: true).English);
    }

    [Fact]
    public void Arabic_words_are_folded_like_the_database_index()
    {
        // Uthmani الصلوٰة (waw + dagger alif) and the plain spelling must give the same term.
        Assert.Equal(LibrarySearchService.NormalizeArabic("الصلاة"), LibrarySearchService.NormalizeArabic("ٱلصَّلَوٰةَ"));
        var (en, ar) = LibrarySearchService.BuildQueries("إِيمَان نماز", all: true);
        Assert.Equal("", en);
        Assert.Equal("ايمان & نماز", ar);
    }

    [Fact]
    public void Query_text_cannot_inject_tsquery_operators()
    {
        var (en, _) = LibrarySearchService.BuildQueries("prayer') | !:* & <-> fasting", all: true);
        Assert.Equal("prayer & fasting", en);
    }

    [Fact]
    public void Markup_and_html_are_stripped()
    {
        Assert.Equal("Narrated Abu Huraira: The Prophet said", LibrarySearchService.StripMarkup("<p>[narrator id=\"1\"]Narrated Abu Huraira[/narrator]: [matn]The Prophet said[/matn]</p>"));
    }

    [Fact]
    public void A_heard_ayah_matches_its_Uthmani_verse_and_ordinary_speech_does_not()
    {
        static QuranHit V(int a, string ar) => new(2, a, "", "", ar, "", "", "");
        var hits = new[]
        {
            V(183, "يَـٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوا۟ كُتِبَ عَلَيْكُمُ ٱلصِّيَامُ كَمَا كُتِبَ عَلَى ٱلَّذِينَ مِن قَبْلِكُمْ لَعَلَّكُمْ تَتَّقُونَ"),
            V(255, "ٱللَّهُ لَآ إِلَـٰهَ إِلَّا هُوَ ٱلْحَىُّ ٱلْقَيُّومُ ۚ لَا تَأْخُذُهُۥ سِنَةٌ وَلَا نَوْمٌ ۚ لَّهُۥ مَا فِى ٱلسَّمَـٰوَٰتِ وَمَا فِى ٱلْأَرْضِ"),
        };
        // As Google's recogniser writes it: plain spelling, no harakat.
        var heard = LibrarySearchService.Skeletons("يا أيها الذين آمنوا كتب عليكم الصيام كما كتب على الذين من قبلكم").ToList();
        Assert.Equal(183, LibrarySearchService.BestAyah(heard, hits)?.Ayah);
        Assert.Equal(255, LibrarySearchService.BestAyah(LibrarySearchService.Skeletons("له ما في السماوات وما في الأرض").ToList(), hits)?.Ayah);
        // A khutbah sentence that shares a few words with a verse is not an ayah.
        Assert.Null(LibrarySearchService.BestAyah(LibrarySearchService.Skeletons("أيها الناس اتقوا الله في رمضان وأكثروا من الصيام").ToList(), hits));
    }
}
