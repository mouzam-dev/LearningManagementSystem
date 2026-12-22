package com.mujassir.daura.core.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What may show over any screen, and what a link or a notification asked to open. */
@Singleton
class AppMessages @Inject constructor() {
    data class Message(val title: String, val text: String)

    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message
    fun show(title: String, text: String) { _message.value = Message(title, text) }
    fun seen() { _message.value = null }

    /** For the parent: it waits behind the parent's check in a child's profile, and is dropped when a child is chosen. */
    private val _forParent = MutableStateFlow<String?>(null)
    /** A `daura://` link. */
    val forParent: StateFlow<String?> = _forParent
    fun openForParent(link: String) { _forParent.value = link }
    fun handled() { _forParent.value = null }
}
