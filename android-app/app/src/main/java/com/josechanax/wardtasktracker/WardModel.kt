package com.josechanax.wardtasktracker

// WardModel.kt
// The data and rules of Ward Task Tracker (Module 3: Cloud Database version).
// The chain of command and the visibility rules come from my Kotlin console program (Module 1)
// and my Android app (Module 2). The list of items now lives in Cloud Firestore, so this file
// only holds the data classes and the pure rules; FirebaseRepo.kt talks to the cloud.
// All names and tasks used for testing are FICTIONAL sample data.

import java.time.LocalDate

/** Where an action item came from, so leaders can look back at what was discussed. */
enum class MeetingType(val label: String) {
    BISHOPRIC("Bishopric meeting"),
    WARD_COUNCIL("Ward council"),
    YOUTH_COUNCIL("Ward youth council"),
    MISSIONARY("Missionary coordination"),
    ONE_ON_ONE("One-on-one / other")
}

/** Whether an item is still open or already finished. */
enum class Status { OPEN, DONE }

/** A calling in the ward. "reportsTo" is the id of the calling above it (null for the bishop). */
data class Calling(
    val id: String,
    val title: String,
    val reportsTo: String?,
    val isBishopric: Boolean = false
)

/** The signed-in person: the name and the calling saved in the cloud profile. */
data class Person(val name: String, val callingId: String)

/** One line in an item's history: who did what, and when. */
data class LogEntry(val date: LocalDate, val by: String, val note: String)

/**
 * A follow-up assigned to a calling. The id is the Firestore document id.
 * createdByUid is the account that created it (only that account can delete it).
 */
data class ActionItem(
    val id: String,
    val title: String,
    val ownerCallingId: String,
    val source: MeetingType,
    val dueDate: LocalDate,
    val status: Status = Status.OPEN,
    val confidential: Boolean = false,
    val createdByUid: String = "",
    val history: List<LogEntry> = emptyList()
)

/** The chain of command: who reports to whom. */
class Directory(val callings: List<Calling>) {
    private val byId: Map<String, Calling> = callings.associateBy { it.id }

    /** Returns the title of a calling, or the id itself if unknown. */
    fun title(id: String): String = byId[id]?.title ?: id

    /** Returns this calling plus every calling below it (recursive). */
    fun subtree(id: String): Set<String> {
        val result = mutableSetOf(id)
        for (child in byId.values.filter { it.reportsTo == id }) {
            result.addAll(subtree(child.id))
        }
        return result
    }

    /** Returns the chain from this calling up to the bishop (the calling itself comes first). */
    fun chainOfCommand(id: String): List<Calling> {
        val chain = mutableListOf<Calling>()
        var current = byId[id]
        while (current != null) {
            chain.add(current)
            current = current.reportsTo?.let { byId[it] }
        }
        return chain
    }

    /** True when the calling is the bishop or one of his counselors. */
    fun isBishopric(callingId: String): Boolean = byId[callingId]?.isBishopric == true
}

/** True if this person may open this item: it is in his/her subtree, and confidential rules pass. */
fun canSee(directory: Directory, viewer: Person, item: ActionItem): Boolean {
    val allowed = directory.subtree(viewer.callingId)
    return item.ownerCallingId in allowed &&
            (!item.confidential ||
                    directory.isBishopric(viewer.callingId) ||
                    item.ownerCallingId == viewer.callingId)
}

/** True if this person may give work to that calling (his/her own calling or one below it). */
fun canAssign(directory: Directory, assigner: Person, ownerCallingId: String): Boolean =
    ownerCallingId in directory.subtree(assigner.callingId)

/** Counts open items that are overdue or due within the next few days. */
fun remindersCount(items: List<ActionItem>, withinDays: Long = 3): Int {
    val limit = LocalDate.now().plusDays(withinDays)
    return items.count { it.status == Status.OPEN && !it.dueDate.isAfter(limit) }
}

/** Returns a short label for an item: DONE, OVERDUE, DUE TODAY or OPEN. */
fun statusLabel(item: ActionItem): String {
    val today = LocalDate.now()
    return when {
        item.status == Status.DONE -> "DONE"
        item.dueDate.isBefore(today) -> "OVERDUE"
        item.dueDate == today -> "DUE TODAY"
        else -> "OPEN"
    }
}

/** Builds the ward's chain of command. The bishop decides the real assignments; these are examples. */
fun buildDirectory(): Directory {
    return Directory(
        listOf(
            Calling("bishop", "Bishop", null, true),
            Calling("c1", "First Counselor", "bishop", true),
            Calling("c2", "Second Counselor", "bishop", true),
            Calling("exec", "Ward Executive Secretary", "bishop"),
            Calling("clerk", "Ward Clerk", "bishop"),
            Calling("eq", "Elders Quorum President", "c1"),
            Calling("min_bro", "Ministering Brother", "eq"),
            Calling("rs", "Relief Society President", "c2"),
            Calling("min_sis", "Ministering Sister", "rs"),
            Calling("yw", "Young Women President", "c2"),
            Calling("primary", "Primary President", "c1"),
            Calling("primary_teacher", "Primary Teacher", "primary"),
            Calling("ss", "Sunday School President", "c1"),
            Calling("ss_teacher", "Sunday School Teacher", "ss"),
            Calling("mission", "Ward Mission Leader", "c2"),
            Calling("missionary", "Ward Missionary", "mission")
        )
    )
}