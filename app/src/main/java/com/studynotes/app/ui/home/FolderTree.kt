package com.studynotes.app.ui.home

import com.studynotes.app.data.local.entity.FolderEntity

fun flattenFolderTree(all: List<FolderEntity>): List<Pair<FolderEntity, Int>> {
    val byParent = all.groupBy { it.parentId }
    val out = ArrayList<Pair<FolderEntity, Int>>()
    fun walk(parentId: Long?, depth: Int) {
        byParent[parentId]
            ?.sortedBy { it.name.lowercase() }
            ?.forEach { folder ->
                out.add(folder to depth)
                walk(folder.id, depth + 1)
            }
    }
    walk(null, 0)
    return out
}

fun folderAndDescendants(all: List<FolderEntity>, rootId: Long): Set<Long> {
    val byParent = all.groupBy { it.parentId }
    val result = mutableSetOf(rootId)
    val queue = ArrayDeque<Long>()
    queue.add(rootId)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        byParent[current]?.forEach { child ->
            if (result.add(child.id)) queue.add(child.id)
        }
    }
    return result
}
