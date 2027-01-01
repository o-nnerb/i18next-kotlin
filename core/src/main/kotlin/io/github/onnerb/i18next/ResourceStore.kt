// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** Bundles by language and then by namespace. */
public typealias Resources = Map<String, Map<String, JsonElement>>

/**
 * Thread-safe storage of translation resources, indexed by language and namespace. What it returns is a snapshot:
 * changing the store afterwards doesn't change it.
 *
 * @property keySeparator splits a key into a path. Null or empty keeps keys whole.
 * @property ignoreJSONStructure when true, a flat key such as `"a.b"` is tried after walking nested objects.
 */
public class ResourceStore(
    data: Resources = emptyMap(),
    public val keySeparator: String? = ".",
    public val ignoreJSONStructure: Boolean = true,
) {
    private val lock = Any()

    // Replaced as a whole on every change, so that readers need no lock.
    @Volatile
    private var storage: Resources = data.mapValues { it.value.toMap() }

    // The instances using this store, told about every change. Held weakly: one that goes away leaves nothing behind.
    private val hubs = CopyOnWriteArrayList<WeakReference<EventHub>>()

    /** Reports this store's changes to [hub], for as long as it lives. */
    internal fun share(hub: EventHub) {
        hubs.removeIf { it.get() == null }
        hubs.add(WeakReference(hub))
    }

    /** Replaces everything the store holds, without reporting it. */
    internal fun replaceAll(resources: Resources) {
        synchronized(lock) { storage = resources.mapValues { it.value.toMap() } }
    }

    private fun changed(event: I18nextEvent) {
        for (hub in hubs) hub.get()?.emit(event)
    }

    /** Everything the store holds (i18next's `toJSON`). */
    public val data: Resources
        get() = storage

    /** The languages the store holds, sorted. */
    public val languages: List<String>
        get() = storage.keys.sorted()

    /** The namespaces the store holds for [lng], sorted. */
    public fun namespaces(lng: String): List<String> = storage[lng]?.keys?.sorted().orEmpty()

    /**
     * Looks [key] up in a bundle, following i18next's `ResourceStore.getResource`: the nested path first, then, when
     * [ignoreJSONStructure] is on, a search that also matches keys containing the separator (`"a.b"` stored flat, or
     * inside a nested object). An empty key is the whole bundle.
     */
    public fun getResource(
        lng: String,
        ns: String,
        key: String,
        keySeparator: String? = this.keySeparator,
        ignoreJSONStructure: Boolean = this.ignoreJSONStructure,
    ): JsonElement? {
        val bundle = getResourceBundle(lng, ns) ?: return null
        if (key.isEmpty()) return bundle

        val nested = bundle.valueAt(split(key, keySeparator))
        if (nested != null && nested != JsonNull) return nested
        if (!ignoreJSONStructure) return nested
        return deepFind(bundle, key, keySeparator)
    }

    /** The resources of [ns] in [lng], or null when the store has none. */
    public fun getResourceBundle(
        lng: String,
        ns: String,
    ): JsonElement? = storage[lng]?.get(ns)

    /** Whether the store holds the namespace [ns] in [lng]. */
    public fun hasResourceBundle(
        lng: String,
        ns: String,
    ): Boolean = getResourceBundle(lng, ns) != null

    /** Every namespace stored for [lng] with its bundle, or null when the language has none. */
    public fun getDataByLanguage(lng: String): Map<String, JsonElement>? = storage[lng]

    /**
     * Whether [lng] has at least one non-empty bundle: an object or array with entries, or a non-empty string. Like
     * i18next, a bare number or boolean doesn't count.
     */
    public fun hasLanguageSomeTranslations(lng: String): Boolean =
        storage[lng]?.values.orEmpty().any { bundle ->
            when (bundle) {
                is JsonObject -> bundle.isNotEmpty()
                is JsonArray -> bundle.isNotEmpty()
                is JsonPrimitive -> bundle.isString && bundle.content.isNotEmpty()
            }
        }

    /** Stores [value] at [key], split by [keySeparator]. With [deep], objects are merged into what exists. */
    public fun addResource(
        lng: String,
        ns: String,
        key: String,
        value: JsonElement,
        deep: Boolean = false,
        overwrite: Boolean = false,
    ) {
        // An empty key addresses the whole bundle, which is replaced.
        val path = if (key.isEmpty()) emptyList() else split(key, keySeparator)
        update(lng, ns) { existing ->
            val bundle = existing ?: JsonObject(emptyMap())
            val current = bundle.valueAt(path)
            val stored = if (deep && current is JsonObject) current.deepExtended(value, overwrite) else value
            TreeEditor(bundle).apply { set(path, stored) }.result()
        }
    }

    /** Stores every entry of [resources] at its key. Readers see all of them or none. */
    public fun addResources(
        lng: String,
        ns: String,
        resources: Map<String, JsonElement>,
    ) {
        if (resources.isEmpty()) return
        update(lng, ns) { existing ->
            val editor = TreeEditor(existing ?: JsonObject(emptyMap()))
            for ((key, value) in resources) {
                editor.set(if (key.isEmpty()) emptyList() else split(key, keySeparator), value)
            }
            editor.result()
        }
    }

    /** Merges [resources] into the bundle: only the top level, or recursively with [deep]. */
    public fun addResourceBundle(
        lng: String,
        ns: String,
        resources: JsonElement,
        deep: Boolean = false,
        overwrite: Boolean = false,
    ) {
        update(lng, ns) { existing ->
            when {
                existing == null -> resources
                deep -> existing.deepExtended(resources, overwrite)
                else -> existing.shallowExtended(resources)
            }
        }
    }

    /** Replaces the bundle outright (used when reloading from a backend). */
    public fun setResourceBundle(
        lng: String,
        ns: String,
        resources: JsonElement,
    ) {
        update(lng, ns) { resources }
    }

    /** Removes a bundle. The language stays, even when it is left empty. */
    public fun removeResourceBundle(
        lng: String,
        ns: String,
    ) {
        synchronized(lock) {
            val bundles = storage[lng]
            if (bundles != null) storage = storage + (lng to (bundles - ns))
        }
        changed(I18nextEvent.Removed(lng, ns))
    }

    private fun update(
        lng: String,
        ns: String,
        change: (JsonElement?) -> JsonElement,
    ) {
        synchronized(lock) {
            val bundles = storage[lng].orEmpty()
            storage = storage + (lng to (bundles + (ns to change(bundles[ns]))))
        }
        changed(I18nextEvent.Added(lng, ns))
    }

    private fun split(
        key: String,
        separator: String?,
    ): List<String> = if (separator.isNullOrEmpty()) listOf(key) else key.split(separator)
}
