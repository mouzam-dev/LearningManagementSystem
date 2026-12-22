package com.mujassir.daura.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Stage
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import java.time.Instant
import java.util.UUID

// Parts of a screen that one feature draws inside another's, so that no feature depends on another. The one that owns the
// part adds it to Hilt; the screen that shows it takes it from [rememberSlots].

/**
 * A setting that is the parent's, shown from a child's profile behind the parent's check (`Routes.ParentSetting`).
 * Contribute with `@Binds @IntoSet`. The visit ends when the person leaves; [Content] needs no check of its own.
 */
interface ParentSettingContent {
    /** `lessons` or `checking`. `account` is the family's own. */
    val which: String
    /** The whole screen, with its top bar. */
    @Composable fun Content(onBack: () -> Unit)
}

/**
 * Where a child is in one place of learning: one for each [Stage], from the feature that knows its book. Contribute with
 * `@Binds @IntoSet`. A place is a text only its own stage reads: an item's id in the Qaida, `surah:ayah` in Nazra and Hifz.
 */
interface LearningPlace {
    val stage: Stage
    /** The place of somebody who starts: the first item, `1:1` in Nazra, `114:1` in Hifz. Called off the main thread. */
    suspend fun beginning(): String
    /** The place a parent has set, or null. Reads the store's memory only. */
    fun placed(child: UUID): String?
    /** Keeps the place in the lesson store. */
    fun place(child: UUID, at: String)
    /** Rows to choose the place with, for a settings card: "Today at", or "Surah" and "Ayah". */
    @Composable fun Picker(at: String, onPick: (String) -> Unit)
    /** Where the child is today, such as "Page 12 · Joined letters" or "Al-Mulk · Ayah 5"; "…" while that is read. */
    @Composable fun today(child: UUID): String

    /** What comes before the child's place, as a quiz can cover it. null at the beginning, or when just that quiz was made already. */
    suspend fun before(child: Child): EarlierContent?
    /** Makes and saves that quiz. */
    suspend fun makeQuiz(child: Child, choice: QuizChoice)
}

/** What a child is taken to know: [name] such as "Al-Fatihah – Al-Baqarah, to ayah 20", [amount] such as "27 ayat". */
data class EarlierContent(val name: String, val amount: String, val count: Int, val ask: Int)
/** [due]: noon of its day. */
data class QuizChoice(val ask: Int, val minimum: Double, val retries: Int, val camera: Boolean, val due: Instant?)

/**
 * The page of one lesson (`Routes.Lesson`), from the feature that keeps lessons of that kind. Contribute with
 * `@Binds @IntoSet`. feature:qaida registers the route once for all kinds, and shows the one whose [kinds] has it.
 */
interface LessonScreens {
    /** `qaida`, or `nazra` and `hifz`. */
    val kinds: Set<String>
    /**
     * The whole screen, with its top bar. [id]: the lesson's. [attempt]: open that result. Say so when either is gone. View models
     * taken with `hiltViewModel()` belong to this visit, and have the route's `kind`, `id` and `attempt` in their `SavedStateHandle`.
     */
    @Composable fun Content(kind: String, id: String, attempt: String?, nav: NavController)
}

/** What the family feature shows in other screens. Each draws nothing where it does not apply. */
interface FamilyParts {
    /** For the top bar of Learn: who is using the app, and the way back to the profile screen. */
    @Composable fun SwitchProfileButton()
    /** At the top of Settings: the current person and "Switch Profile". */
    @Composable fun ProfileSection(modifier: Modifier)
    /** The second line of the "Account Setup" row in Settings, such as "You and 3 children on this phone". */
    @Composable fun accountSubtitle(): String
    /** A card with the parent's comments on an attempt. [child]: whose attempt it is. */
    @Composable fun Comments(attempt: UUID, child: UUID?, modifier: Modifier)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface Slots {
    fun parentSettings(): Set<@JvmSuppressWildcards ParentSettingContent>
    fun places(): Set<@JvmSuppressWildcards LearningPlace>
    fun lessons(): Set<@JvmSuppressWildcards LessonScreens>
    fun family(): FamilyParts
}

@Module
@InstallIn(SingletonComponent::class)
interface SlotsModule {
    // So that the app builds while a feature has not added its own.
    @Multibinds fun parentSettings(): Set<ParentSettingContent>
    @Multibinds fun places(): Set<LearningPlace>
    @Multibinds fun lessons(): Set<LessonScreens>
}

@Composable
fun rememberSlots(): Slots {
    val context = LocalContext.current.applicationContext
    return remember(context) { EntryPointAccessors.fromApplication(context, Slots::class.java) }
}
