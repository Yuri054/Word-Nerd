package com.wordnerd.dictionary.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Forest
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.ui.graphics.vector.ImageVector

enum class Category(val label: String, val icon: ImageVector) {
    NATURE("Nature & Sky", Icons.Outlined.Forest),
    FEELINGS("Moods & Feelings", Icons.Outlined.Favorite),
    PEOPLE("People & Characters", Icons.Outlined.Face),
    WANDERING("Travel & Wandering", Icons.Outlined.Explore),
    WORDS("Words & Books", Icons.Outlined.AutoStories),
    BODY("Body & Senses", Icons.Outlined.Fingerprint),
    TIME("Time & Seasons", Icons.Outlined.Schedule),
    FOOD("Food & Drink", Icons.Outlined.Restaurant),
    MISCHIEF("Mischief & Nonsense", Icons.Outlined.TheaterComedy),
    MIND("Mind & Thought", Icons.Outlined.Psychology),
    EPONYMS("Words from Names", Icons.Outlined.HistoryEdu),

    /** Words the user added, by hand or sent from another app such as Buchmory. */
    MY_WORDS("My Words", Icons.Outlined.EditNote),
}

data class Word(
    val word: String,
    val pronunciation: String,
    val partOfSpeech: String,
    val definition: String,
    val origin: String,
    val example: String,
    val category: Category,
    /** Where a word you added was found, e.g. "Endurance by Alfred Lansing". */
    val source: String = "",
) {
    val isUserAdded: Boolean get() = category == Category.MY_WORDS

    /** Stable identifier used for navigation and favourites. */
    val id: String get() = word.lowercase()
    val initial: Char get() = word.first().uppercaseChar()
}
