import ReciteEngine
import SwiftUI

// Tajweed explained in Urdu, for those who chose it as their supporting language. Arabic inside a sentence is marked as
// {letters}, for the chosen Arabic font (see `UrduText`).

/// Whether tajweed is explained in Urdu: when that is the supporting language.
@propertyWrapper @MainActor
struct ExplainsInUrdu: DynamicProperty {
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    var wrappedValue: Bool { language == .urdu }
}

/// An explanation in English or Urdu. The English takes the font around it.
struct ExplanationText: View {
    let english: String
    let urdu: String
    var size = UrduText.Size.small
    @ExplainsInUrdu private var inUrdu

    init(_ english: String, urdu: String, size: UrduText.Size = .small) {
        (self.english, self.urdu, self.size) = (english, urdu, size)
    }

    var body: some View {
        if inUrdu {
            UrduText(urdu, size: size)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
        } else {
            Text(english)
        }
    }
}

extension View {
    /// Lays out an explanation from the right when it is in Urdu.
    func explained(inUrdu: Bool) -> some View {
        environment(\.layoutDirection, inUrdu ? .rightToLeft : .leftToRight)
    }
}

/// A rule explained in Urdu: when it applies and what to do about it. Its name stays in Arabic.
struct UrduRule {
    let meaning: String
    let tip: String

    init(_ meaning: String, _ tip: String) { (self.meaning, self.tip) = (meaning, tip) }
}

extension Rule {
    var urdu: UrduRule {
        switch self {
        case .word: .init("لفظ رہ گیا یا سنائی نہیں دیا۔", "لفظ سنیں، پھر رکے بغیر آیت دوبارہ پڑھیں۔")
        case .letter: .init("کوئی حرف درست ادا نہیں ہوا، رہ گیا یا زیادہ ہو گیا۔", "لفظ سنیں اور ہر حرف کو اس کے مخرج سے ادا کریں۔")
        case .vowel: .init("زبر، زیر یا پیش درست ادا نہیں ہوا۔", "حرکت کو غور سے سنیں، پھر لفظ آہستہ پڑھیں۔")
        case .shadda: .init("تشدید والا حرف دو بار، ملا کر پڑھا جاتا ہے۔", "آگے بڑھنے سے پہلے حرف پر ذرا ٹھہریں۔")
        case .maddNatural: .init("مد کا وہ حرف جس کے بعد ہمزہ یا سکون نہ ہو۔", "دو حرکات کے برابر کھینچیں، نہ کم نہ زیادہ۔")
        case .maddSeparated: .init("مد کا حرف لفظ کے آخر میں ہو اور اگلا لفظ ہمزہ سے شروع ہو۔", "چار یا پانچ حرکات کے برابر کھینچیں۔ بعض طریقوں میں دو حرکات بھی ہیں۔")
        case .maddJoined: .init("مد کے حرف کے بعد اسی لفظ میں ہمزہ ہو۔", "چار یا پانچ حرکات کے برابر کھینچیں، دو حرکات جتنا مختصر کبھی نہ کریں۔")
        case .maddNecessary: .init("مد کے حرف کے بعد ایسا حرف ہو جس پر ہمیشہ سکون یا تشدید ہو۔", "پوری چھ حرکات کے برابر کھینچیں۔")
        case .maddAtStop: .init("جب لفظ پر وقف کریں تو آخری حرف سے پہلے مد کا حرف ہو۔", "دو، چار یا چھ حرکات کے برابر کھینچیں، اور ایک ہی مقدار پر قائم رہیں۔")
        case .maddSoft: .init("زبر کے بعد {وْ} یا {يْ}، جب وقف کرتے ہوئے آخری حرف سے پہلے ہو۔", "وقف میں نرمی سے دو، چار یا چھ حرکات کے برابر کھینچیں۔")
        case .maddBadal: .init("ہمزہ کے فوراً بعد مد کا حرف ہو۔", "مدِّ طبعی کی طرح دو حرکات کے برابر کھینچیں۔")
        case .maddEven: .init("ایک تلاوت میں ایک قسم کی ہر مد برابر کھینچی جاتی ہے۔", "اس مد کی ایک مقدار چن لیں اور آخر تک وہی رکھیں۔")
        case .maddExtra: .init("جہاں مد نہیں ہے وہاں حرکت کو کھینچا گیا۔", "حرکت مختصر رکھیں اور فوراً اگلے حرف پر جائیں۔")
        case .ghunnah: .init("{نّ} اور {مّ} کی ناک سے نکلنے والی آواز۔", "آواز کو دو حرکات کے برابر ناک میں روکیں۔")
        case .qalqalah: .init("حروف {ق ط ب ج د} ساکن ہوں تو ہلکی سی جنبش کے ساتھ ادا ہوتے ہیں۔", "حرف کو جنبش دیں، مگر کوئی حرکت نہ بڑھائیں۔")
        case .ikhfa: .init("پندرہ حروف میں سے کسی سے پہلے {نْ} یا تنوین چھپا کر پڑھی جاتی ہے، اظہار اور ادغام کے درمیان۔", "زبان کو {ن} کی جگہ نہ لگائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔")
        case .iqlab: .init("{ب} سے پہلے {نْ} یا تنوین، چھپی ہوئی {م} سے بدل جاتی ہے۔", "ہونٹ ہلکے سے ملائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔")
        case .idghamGhunnah: .init("{نْ} یا تنوین {ي ن م و} میں غنہ کے ساتھ مل جاتی ہے۔", "{ن} نہ پڑھیں۔ اگلے حرف میں ملا کر دو حرکات کے برابر غنہ کریں۔")
        case .idgham: .init("{نْ} یا تنوین {ل} یا {ر} میں غنہ کے بغیر مل جاتی ہے۔", "{ن} نہ پڑھیں۔ سیدھا {ل} یا {ر} پر جائیں۔")
        }
    }

    /// What is checked, for the rules that are always on.
    var checkedUrdu: String {
        switch self {
        case .word: "ہر لفظ پڑھا جائے، اور ترتیب سے پڑھا جائے۔"
        case .letter: "ہر حرف درست ادا ہو، نہ کوئی رہے نہ بڑھے۔"
        case .vowel: "زبر، زیر، پیش اور سکون۔"
        case .shadda: "تشدید والا حرف دہرا ادا ہو۔"
        default: urdu.meaning
        }
    }
}

extension CheckMode {
    var aboutUrdu: String {
        switch self {
        case .basic: "الفاظ، حروف اور حرکات کی جانچ۔"
        case .tajweed: "تجوید کے مشورے بھی۔ ان سے نمبر کم نہیں ہوتے۔"
        }
    }
}

extension TajweedColour {
    var aboutUrdu: String {
        switch self {
        case .necessary: "چھ حرکات کے برابر کھینچیں۔"
        case .joined: "چار یا پانچ حرکات کے برابر کھینچیں۔"
        case .separated: "مدِّ منفصل چار یا پانچ حرکات، اور آیت کے آخر میں وقف سے پہلے کی مد دو، چار یا چھ حرکات۔"
        case .natural: "عام مد: دو حرکات۔ یہ تقریباً ہر سطر میں ہے۔"
        case .nasal: "{نّ} یا {مّ}: آواز کو دو حرکات کے برابر ناک میں روکیں۔"
        case .merged: "{نْ} یا تنوین {ي ن م و} میں، یا {مْ} اگلی {م} میں مل جائے: دو حرکات کے برابر غنہ کریں۔"
        case .mergedPlain: "{نْ} یا تنوین سیدھی {ل} یا {ر} میں مل جاتی ہے، غنہ کے بغیر۔"
        case .hidden: "{نْ}، تنوین یا {مْ} کو اگلے حرف سے پہلے چھپائیں اور دو حرکات کے برابر غنہ کریں۔"
        case .turned: "{ب} سے پہلے {نْ} یا تنوین چھپی ہوئی {م} کی طرح پڑھی جاتی ہے، دو حرکات کے برابر۔"
        case .qalqalah: "حروف {ق ط ب ج د} پر حرکت نہ ہو تو حرف کو جنبش دیں۔"
        case .heavy: "تفخیم: {خ ص ض غ ط ق ظ}، موٹی {ر}، اور لفظ اللہ کا {ل} جب اس سے پہلے زبر یا پیش ہو۔ انہیں منہ بھر کر پڑھیں۔"
        case .silent: "وہ حروف جو لکھے جاتے ہیں مگر ملا کر پڑھنے میں ادا نہیں ہوتے۔"
        }
    }
}

extension TajweedRule {
    var urdu: UrduRule {
        switch self {
        case .necessary: Rule.maddNecessary.urdu
        case .joined: Rule.maddJoined.urdu
        case .separated: Rule.maddSeparated.urdu
        // A soft madd at a stop is held the same way.
        case .atStop: .init("جب لفظ پر وقف کریں تو آخری حرف سے پہلے مد کا حرف ہو، یا زبر کے بعد {وْ} یا {يْ}۔", Rule.maddAtStop.urdu.tip)
        case .natural: Rule.maddNatural.urdu
        case .ghunnah: Rule.ghunnah.urdu
        case .ikhfa: Rule.ikhfa.urdu
        case .iqlab: Rule.iqlab.urdu
        case .idghamGhunnah: Rule.idghamGhunnah.urdu
        case .idgham: Rule.idgham.urdu
        case .qalqalah: Rule.qalqalah.urdu
        case .silent: .init("وہ حرف جو لکھا جاتا ہے مگر ملا کر پڑھنے میں ادا نہیں ہوتا۔", "اسے چھوڑ کر اگلے حرف پر جائیں۔")
        case .mimIkhfa: .init("{ب} سے پہلے {مْ} ہلکی سی چھپا کر پڑھی جاتی ہے۔", "ہونٹ ہلکے سے ملائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔")
        case .mimIdgham: .init("{مْ} اپنے بعد والی {م} میں مل جاتی ہے۔", "تشدید والی ایک {م} پڑھیں اور دو حرکات کے برابر غنہ کریں۔")
        case .letterIdgham: .init("ساکن حرف اپنے بعد آنے والے اسی یا قریبی حرف میں مل جاتا ہے۔", "سیدھا اگلے حرف پر جائیں اور اسے تشدید سے پڑھیں۔")
        case .heavy: .init("حروف {خ ص ض غ ط ق ظ} ہمیشہ موٹے پڑھے جاتے ہیں: زبان کا پچھلا حصہ اوپر اٹھتا ہے۔", "آواز سے منہ بھر لیں۔ زبر کے ساتھ حرف سب سے زیادہ موٹا اور زیر کے ساتھ سب سے کم ہوتا ہے۔")
        case .heavyRa: .init("{ر} پر زبر یا پیش ہو تو موٹی پڑھی جاتی ہے، اور اکثر اس وقت بھی جب {ر} ساکن ہو اور اس سے پہلے زبر یا پیش ہو۔", "زبان کا پچھلا حصہ اوپر اٹھائیں، اور {ر} کو بار بار نہ دہرائیں۔")
        case .heavyLam: .init("لفظ اللہ کا {ل} زبر یا پیش کے بعد موٹا، اور زیر کے بعد باریک پڑھا جاتا ہے۔", "زبان کا پچھلا حصہ صرف {ل} کے لیے اٹھائیں، اور {ه} کو باریک رکھیں۔")
        }
    }
}
