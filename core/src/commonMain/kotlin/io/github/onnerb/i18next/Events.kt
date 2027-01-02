// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What a collector that is behind still gets; the oldest events give way. */
private const val BUFFERED_EVENTS = 1000

/** A key that `t` could not resolve, handed to [I18nextOptions.missingKeyHandler] or saved through the backend. */
public data class MissingKey(
    /** The languages to save the key for. */
    val languages: List<String>,
    /** The namespace the key was looked up in. */
    val namespace: String,
    /** The key that was not found, with its plural suffix if it has one. */
    val key: String,
    /** What would be stored for the key: the default value, or the key itself. */
    val fallbackValue: String?,
    /** The key exists, but its text differs from the `defaultValue` given ([I18nextOptions.updateMissing]). */
    val isUpdate: Boolean,
)

/** What [I18next.events] reports. */
public sealed interface I18nextEvent {
    /** [I18next.initialize] finished. */
    public data object Initialized : I18nextEvent

    /** A change of language was asked for. */
    public data class LanguageChanging(
        /** The language asked for. */
        val language: String?,
    ) : I18nextEvent

    /** The active language changed. */
    public data class LanguageChanged(
        /** The language now active. */
        val language: String?,
    ) : I18nextEvent

    /** A bundle was read from the backend. */
    public data class Loaded(
        /** The bundle read. */
        val key: ResourceKey,
    ) : I18nextEvent

    /** A bundle couldn't be read from the backend. */
    public data class FailedLoading(
        /** The bundle and what went wrong. */
        val failure: LoadFailure,
    ) : I18nextEvent

    /** `t` did not find a key and `saveMissing` is on. [value] is what `t` returned. */
    public data class Missing(
        /** What was reported. */
        val missing: MissingKey,
        /** What `t` was about to return, before interpolation. */
        val value: String,
    ) : I18nextEvent

    /** Resources were added to, or replaced in, the store. */
    public data class Added(
        /** The language of the bundle that changed. */
        val language: String,
        /** The namespace of the bundle that changed. */
        val namespace: String,
    ) : I18nextEvent

    /** A bundle was removed from the store. */
    public data class Removed(
        /** The language of the bundle that removed. */
        val language: String,
        /** The namespace of the bundle that removed. */
        val namespace: String,
    ) : I18nextEvent
}

internal class EventHub {
    private val mutable =
        MutableSharedFlow<I18nextEvent>(
            extraBufferCapacity = BUFFERED_EVENTS,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    val flow: SharedFlow<I18nextEvent> = HubFlow(this, mutable.asSharedFlow())

    fun emit(event: I18nextEvent) {
        mutable.tryEmit(event)
    }

    /** Does nothing: calling it is what holds on to the hub. */
    fun keep() = Unit
}

// The store holds the hub weakly: whoever keeps or collects the flow keeps the hub, and so the events coming.
private class HubFlow(
    private val hub: EventHub,
    private val events: SharedFlow<I18nextEvent>,
) : SharedFlow<I18nextEvent> by events {
    override suspend fun collect(collector: FlowCollector<I18nextEvent>): Nothing {
        try {
            events.collect(collector)
        } finally {
            hub.keep()
        }
    }
}
