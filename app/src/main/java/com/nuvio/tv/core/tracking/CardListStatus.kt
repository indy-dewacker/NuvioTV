package com.nuvio.tv.core.tracking

/** Where an item sits on the user's tracker list, as a card badge shows it. */
enum class CardListStatus {
    WATCHING,
    REWATCHING,
    PLANNING,
    PAUSED,
    DROPPED,
    COMPLETED
}

fun interface ListStatusLookup {
    fun statusOf(itemId: String): CardListStatus?
}

val NoListStatusLookup = ListStatusLookup { null }
