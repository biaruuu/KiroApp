package com.biaruuu.kiro.ui.search

import com.biaruuu.kiro.R

internal data class GenreDefinition(
    val name: String,
    val description: String,
    val icon: Int,
    val primary: String,
    val fallback: String,
    val related: List<String>,
    val horizontalBias: Float = 0f,
)

// AniList's demographic labels and School are tags. Anti-Hero approximates the Villains shelf.
// Every other label (including Thriller, Psychological and Mecha) is an AniList genre.
internal val genreTags = mapOf(
    "Shojo" to "Shoujo", "Shonen" to "Shounen", "Seinen" to "Seinen",
    "Villains" to "Anti-Hero", "School" to "School",
)

internal const val BANNER_ROOT = "https://s4.anilist.co/file/anilistcdn/media/anime/banner/"

// Stable AniList banner filenames, independent of the live ranking for each genre.
internal val genreCatalog = listOf(
    GenreDefinition("Action", "High-energy battles and explosive adventures.", R.drawable.genre_action,
        "101922-33MtJGsUSxga", "113415-jQBSkxWAAk83", listOf("Adventure", "Comedy", "Fantasy", "Sci-Fi"), .65f),
    GenreDefinition("Adventure", "Discover new worlds and unforgettable journeys.", R.drawable.genre_adventure,
        "153518-7uRvV7SLqmHV", "21-wf37VakJmZqs", listOf("Action", "Comedy", "Fantasy", "Drama")),
    GenreDefinition("Comedy", "A little chaos and plenty of laughs.", R.drawable.genre_comedy,
        "10165-1O0xQsic1qpB", "21804-K0xl0PE1PfHt", listOf("Romance", "Slice of Life", "Action", "School"), -.32f),
    GenreDefinition("Drama", "Emotional stories and unforgettable moments.", R.drawable.genre_drama,
        "20954-f30bHMXa5Qoe", "21519-1ayMXgNlmByb", listOf("Romance", "Slice of Life", "Psychological", "Fantasy")),
    GenreDefinition("Fantasy", "Enter worlds filled with magic and mystery.", R.drawable.genre_fantasy,
        "154587-ivXNJ23SM1xB", "10087-32MFY9VnJQ7I", listOf("Action", "Adventure", "Romance", "Supernatural"), -.14f),
    GenreDefinition("Music", "Discover the stories behind every performance.", R.drawable.genre_music,
        "20665-j4kSsfhfkM24", "130003-5F90a7BtsPQN", listOf("Drama", "Slice of Life", "Romance", "Comedy"), .16f),
    GenreDefinition("Romance", "First loves, unexpected feelings and second chances.", R.drawable.genre_romance,
        "147103-MwFq1R7jphZT", "14227-X5LpJ40O61qu", listOf("Comedy", "Drama", "Slice of Life", "Fantasy")),
    GenreDefinition("Sci-Fi", "Explore distant galaxies and futuristic worlds.", R.drawable.genre_scifi,
        "30-gEMoHHIqxDgN", "99423-OQfem628gdxD", listOf("Action", "Adventure", "Mecha", "Mystery")),
    GenreDefinition("Seinen", "Complex characters and thought-provoking stories.", R.drawable.genre_seinen,
        "21366-oIjFSx0sm2eG", "136430-ktoFZnyubhHg", listOf("Action", "Drama", "Psychological", "Thriller"), .12f),
    GenreDefinition("Shojo", "Friendship, romance and growing up.", R.drawable.genre_shojo,
        "105334-dPfrCyZ8GkOI", "853-03VYT300hMaf", listOf("Romance", "Comedy", "Drama", "Fantasy"), .52f),
    GenreDefinition("Shonen", "Big dreams, fierce rivals and epic battles.", R.drawable.genre_shonen,
        "97940-1URQdQ4U1a0b", "1735", listOf("Action", "Adventure", "Comedy", "Fantasy")),
    GenreDefinition("Slice of Life", "Find something special in everyday moments.", R.drawable.genre_slice,
        "5680-Mc9n4eFI4i0Y", "99426-KsFVCSwVC3x3", listOf("Comedy", "Romance", "Drama", "Music"), .38f),
    GenreDefinition("Sports", "Fierce competition and the pursuit of victory.", R.drawable.genre_sports,
        "153658-7MePQPgSHrH1", "137822-oevspckMGLuY", listOf("Shonen", "Drama", "Comedy", "School"), .15f),
    GenreDefinition("Supernatural", "Discover spirits, strange powers and hidden worlds.", R.drawable.genre_supernatural,
        "101280-9t7J3774n955", "20623-xb9PPf8rGOsG", listOf("Action", "Fantasy", "Mystery", "Horror")),
    GenreDefinition("Thriller", "Suspenseful stories that keep you guessing.", R.drawable.genre_thriller,
        "1535", "19-kJhwsB0Z97tL", listOf("Mystery", "Psychological", "Drama", "Horror")),
    GenreDefinition("Villains", "Meet the characters who embrace the dark side.", R.drawable.genre_villains,
        "20832-NswCiSYMoI2k", "2904-X71fcvE83n3s", listOf("Action", "Fantasy", "Psychological", "Supernatural")),
)
