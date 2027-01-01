// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The parts of i18next's path handling that work on a JSON tree.

/** The deepest level [TreeEditor.set] creates: a longer path ends in one key. */
private const val MAXIMUM_PATH_DEPTH = 100

private val JsonElement.isContainer: Boolean
    get() = this is JsonObject || this is JsonArray

/** A string, number or boolean. */
private val JsonElement.isScalar: Boolean
    get() = this is JsonPrimitive && this !is JsonNull

/** JavaScript truthiness: not null, `false`, `0` or `""`. */
internal val JsonElement.isTruthy: Boolean
    get() =
        when {
            this === JsonNull -> false
            this !is JsonPrimitive -> true
            isString -> content.isNotEmpty()
            content == "true" -> true
            content == "false" -> false
            else -> content.toDoubleOrNull().let { it != null && it != 0.0 && !it.isNaN() }
        }

/** Walks [path] through objects (by key) and arrays (by index). */
internal fun JsonElement.valueAt(path: List<String>): JsonElement? {
    var current = this
    for (segment in path) {
        current =
            when (current) {
                is JsonObject -> current[segment]
                is JsonArray -> segment.toIntOrNull()?.let(current::getOrNull)
                else -> null
            } ?: return null
    }
    return current
}

/** i18next's `deepFind`: tolerates keys that contain the separator at any depth. */
internal fun deepFind(
    root: JsonElement,
    path: String,
    separator: String?,
): JsonElement? {
    if (root !is JsonObject) return null
    val direct = root[path]
    if (direct != null && direct.isTruthy) return direct
    if (separator.isNullOrEmpty()) return direct

    val tokens = path.split(separator)
    var current: JsonElement? = root
    var index = 0
    while (index < tokens.size) {
        val container = current?.takeIf { it.isContainer } ?: return null
        var next: JsonElement? = null
        val candidate = StringBuilder()
        var end = index
        while (end < tokens.size) {
            if (end != index) candidate.append(separator)
            candidate.append(tokens[end])
            next = (container as? JsonObject)?.get(candidate.toString())
            if (next != null) {
                if (next.isScalar && end < tokens.size - 1) {
                    end++
                    continue
                }
                index += end - index + 1
                break
            }
            end++
        }
        current = next
    }
    return current
}

/** Recursive merge. Existing leaves are replaced only when [overwrite] is true. */
internal fun JsonElement.deepExtended(
    other: JsonElement,
    overwrite: Boolean,
): JsonElement {
    if (this !is JsonObject || other !is JsonObject) return if (overwrite) other else this
    val target = LinkedHashMap<String, JsonElement>(this)
    for ((key, value) in other) {
        target[key] = target[key]?.deepExtended(value, overwrite) ?: value
    }
    return JsonObject(target)
}

/** Top-level merge where [other] wins. */
internal fun JsonElement.shallowExtended(other: JsonElement): JsonElement {
    if (this !is JsonObject || other !is JsonObject) return other
    return JsonObject(this + other)
}

/**
 * Stores values at paths of a tree, as i18next's `setPath` does. The tree it starts from is never changed: a container
 * is copied the first time something is written in it, and only then, so that many writes don't copy it many times.
 *
 * What is already there is kept: a text, `true` or a number other than zero on the way can't hold the rest of the path,
 * which then becomes one key (`"a.b"`) next to it. An empty text, zero, `false` and `null` give way.
 */
internal class TreeEditor(
    root: JsonElement,
) {
    private class ObjectNode(
        val fields: LinkedHashMap<String, Any>,
    )

    private class ArrayNode(
        val items: ArrayList<Any>,
    )

    // A JsonElement, or one of the nodes above once it was written to.
    private var root: Any = root

    fun set(
        path: List<String>,
        value: JsonElement,
    ) {
        if (path.isEmpty()) {
            root = value
            return
        }
        // A list at the root that can't take the path is left as it is.
        root = editable(root) ?: ObjectNode(LinkedHashMap())
        store(root, value, path, 0)
    }

    fun result(): JsonElement = freeze(root)

    private fun editable(node: Any): Any? =
        when (node) {
            is ObjectNode, is ArrayNode -> node
            is JsonObject -> ObjectNode(LinkedHashMap<String, Any>(node))
            is JsonArray -> ArrayNode(ArrayList<Any>(node))
            else -> null
        }

    /** False when [path] can't be stored under [node], which is then unchanged. */
    private fun store(
        node: Any,
        value: JsonElement,
        path: List<String>,
        depth: Int,
    ): Boolean {
        val head = path[depth]
        val isLast = depth == path.lastIndex
        if (node is ObjectNode) {
            if (isLast) {
                node.fields[head] = value
                return true
            }
            val child = place(node.fields[head] ?: JsonNull, value, path, depth)
            if (child != null) {
                node.fields[head] = child
            } else {
                node.fields[path.subList(depth, path.size).joinToString(".")] = value
            }
            return true
        }
        if (node !is ArrayNode) return false

        // A list grows to take an index near its end; anything else becomes a key of the object around it.
        val index = head.toIntOrNull() ?: return false
        if (index < 0 || index > node.items.size + 100) return false
        val child = if (isLast) value else place(node.items.getOrNull(index) ?: JsonNull, value, path, depth)
        if (child == null) return false
        while (node.items.size <= index) node.items.add(JsonNull)
        node.items[index] = child
        return true
    }

    /** Stores the rest of the path in [child] and returns what takes its place, or null when it can't hold it. */
    private fun place(
        child: Any,
        value: JsonElement,
        path: List<String>,
        depth: Int,
    ): Any? {
        if (depth >= MAXIMUM_PATH_DEPTH) return null
        var target = editable(child)
        if (target == null) {
            if ((child as JsonElement).isTruthy) return null
            target = ObjectNode(LinkedHashMap())
        }
        return if (store(target, value, path, depth + 1)) target else null
    }

    private fun freeze(node: Any): JsonElement =
        when (node) {
            is ObjectNode -> JsonObject(node.fields.mapValues { freeze(it.value) })
            is ArrayNode -> JsonArray(node.items.map(::freeze))
            else -> node as JsonElement
        }
}
