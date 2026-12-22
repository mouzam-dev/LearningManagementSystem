package com.mujassir.daura.core.data.people

/** Asks for the phone's fingerprint, face or screen lock, before the parent's part opens. The family feature does it. */
interface ParentCheck {
    /** The phone has a screen lock to ask for. */
    val available: Boolean
    /** true: a parent is here, or the lock is off. Shows the system's own prompt over the app. */
    suspend fun ask(): Boolean
}
