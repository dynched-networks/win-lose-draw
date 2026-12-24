package com.dynched.winlosedraw

import android.app.Application

/** Keeps one drawing session alive for as long as the app process lives. */
class WinLoseDrawApp : Application() {

    lateinit var session: DrawingSession
        private set

    /** Shuffled idea decks; kept here so rotation does not reset them. */
    val wordDeck = WordDeck()

    override fun onCreate() {
        super.onCreate()
        session = DrawingSession()
    }
}
