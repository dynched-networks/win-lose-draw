package com.dynched.winlosedraw

import android.app.Application

/** Keeps one drawing session alive for as long as the app process lives. */
class WinLoseDrawApp : Application() {

    lateinit var session: DrawingSession
        private set

    override fun onCreate() {
        super.onCreate()
        session = DrawingSession()
    }
}
