package com.josechanax.wardtasktracker

// FirebaseRepo.kt
// All the communication with the cloud lives here.
//  - Firebase Authentication: create account, sign in, sign out (email + password).
//  - Cloud Firestore: two collections.
//      users/{uid}  -> name, callingId, email
//      items/{id}   -> title, ownerCallingId, visibleTo, source, dueDate, status,
//                      confidential, createdByUid, history (list of notes)
// The four database operations are: INSERT (addItem), RETRIEVE (listenToItems),
// MODIFY (addNote, complete) and DELETE (deleteItem).
// Firebase calls are asynchronous, so every function reports its result with a callback.

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.time.LocalDate

/** Talks to Firebase Authentication and Cloud Firestore for the whole app. */
class FirebaseRepo(private val directory: Directory) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    /** The id of the signed-in account, or null when nobody is signed in. */
    fun currentUid(): String? = auth.currentUser?.uid

    // ----------------------------------------------------------------------------------------
    // Authentication
    // ----------------------------------------------------------------------------------------

    /** Creates an account and saves the person's name and calling in users/{uid}. */
    fun signUp(
        email: String, password: String, name: String, callingId: String,
        onResult: (Person?, String?) -> Unit
    ) {
        auth.createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid
                if (uid == null) {
                    onResult(null, "The account was created but no user id was returned.")
                    return@addOnSuccessListener
                }
                val profile = mapOf("name" to name, "callingId" to callingId, "email" to email)
                db.collection("users").document(uid).set(profile)
                    .addOnSuccessListener { onResult(Person(name, callingId), null) }
                    .addOnFailureListener { onResult(null, it.message ?: "Could not save the profile.") }
            }
            .addOnFailureListener { onResult(null, it.message ?: "Could not create the account.") }
    }

    /** Signs in with email and password, then loads the person's profile from Firestore. */
    fun signIn(email: String, password: String, onResult: (Person?, String?) -> Unit) {
        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { loadProfile(onResult) }
            .addOnFailureListener { onResult(null, it.message ?: "Could not sign in.") }
    }

    /** Reads users/{uid} for the signed-in account (also used when the app opens already signed in). */
    fun loadProfile(onResult: (Person?, String?) -> Unit) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            onResult(null, null)
            return
        }
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                val name = doc.getString("name")
                val callingId = doc.getString("callingId")
                if (name != null && callingId != null) {
                    onResult(Person(name, callingId), null)
                } else {
                    onResult(null, "No profile was found for this account.")
                }
            }
            .addOnFailureListener { onResult(null, it.message ?: "Could not load the profile.") }
    }

    /** Signs the current account out. */
    fun signOut() {
        auth.signOut()
    }

    // ----------------------------------------------------------------------------------------
    // Database operations on the "items" collection
    // ----------------------------------------------------------------------------------------

    /**
     * RETRIEVE (query) + live updates. Asks Firestore for every item whose "visibleTo" list contains
     * this calling. Firestore calls onChange now and again every time the data changes in the cloud.
     * Call remove() on the returned registration to stop listening.
     */
    fun listenToItems(
        callingId: String,
        onChange: (List<ActionItem>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return db.collection("items")
            .whereArrayContains("visibleTo", callingId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error.message ?: "Could not read the items.")
                    return@addSnapshotListener
                }
                onChange(snapshot?.documents?.mapNotNull { toItem(it) } ?: emptyList())
            }
    }

    /**
     * INSERT. Saves a new item. "visibleTo" holds the owner calling and every calling above it,
     * so a leader automatically sees the items of the callings below him or her.
     */
    fun addItem(
        by: Person, uid: String, title: String, ownerCallingId: String,
        source: MeetingType, dueDate: LocalDate, confidential: Boolean,
        onDone: (String?) -> Unit
    ) {
        val visibleTo = directory.chainOfCommand(ownerCallingId).map { it.id }
        val created = historyEntry(by.name, "Created from: ${source.label}")
        val data = hashMapOf<String, Any>(
            "title" to title,
            "ownerCallingId" to ownerCallingId,
            "visibleTo" to visibleTo,
            "source" to source.name,
            "dueDate" to dueDate.toString(),
            "status" to Status.OPEN.name,
            "confidential" to confidential,
            "createdByUid" to uid,
            "history" to listOf(created)
        )
        db.collection("items").add(data)
            .addOnSuccessListener { onDone(null) }
            .addOnFailureListener { onDone(it.message ?: "Could not save the item.") }
    }

    /** MODIFY. Adds one note to the history of an item. */
    fun addNote(itemId: String, by: String, note: String, onDone: (String?) -> Unit) {
        db.collection("items").document(itemId)
            .update("history", FieldValue.arrayUnion(historyEntry(by, note)))
            .addOnSuccessListener { onDone(null) }
            .addOnFailureListener { onDone(it.message ?: "Could not save the note.") }
    }

    /** MODIFY. Marks an item as DONE and records it in the history. */
    fun complete(itemId: String, by: String, note: String, onDone: (String?) -> Unit) {
        val changes = mapOf(
            "status" to Status.DONE.name,
            "history" to FieldValue.arrayUnion(historyEntry(by, "Completed: $note"))
        )
        db.collection("items").document(itemId).update(changes)
            .addOnSuccessListener { onDone(null) }
            .addOnFailureListener { onDone(it.message ?: "Could not update the item.") }
    }

    /** DELETE. Removes an item from the cloud for good. */
    fun deleteItem(itemId: String, onDone: (String?) -> Unit) {
        db.collection("items").document(itemId).delete()
            .addOnSuccessListener { onDone(null) }
            .addOnFailureListener { onDone(it.message ?: "Could not delete the item.") }
    }

    // ----------------------------------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------------------------------

    /** Builds one history line as a map, the format Firestore stores inside the "history" list. */
    private fun historyEntry(by: String, note: String): Map<String, String> =
        mapOf("date" to LocalDate.now().toString(), "by" to by, "note" to note)

    /** Converts a Firestore document into an ActionItem, or null if a required field is missing. */
    private fun toItem(doc: DocumentSnapshot): ActionItem? {
        val title = doc.getString("title") ?: return null
        val owner = doc.getString("ownerCallingId") ?: return null
        val due = doc.getString("dueDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return null
        val source = MeetingType.entries.firstOrNull { it.name == doc.getString("source") }
            ?: MeetingType.ONE_ON_ONE
        val status = Status.entries.firstOrNull { it.name == doc.getString("status") } ?: Status.OPEN
        val history = (doc.get("history") as? List<*>)?.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val date = (map["date"] as? String)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: return@mapNotNull null
            LogEntry(date, map["by"] as? String ?: "", map["note"] as? String ?: "")
        } ?: emptyList()
        return ActionItem(
            id = doc.id,
            title = title,
            ownerCallingId = owner,
            source = source,
            dueDate = due,
            status = status,
            confidential = doc.getBoolean("confidential") ?: false,
            createdByUid = doc.getString("createdByUid") ?: "",
            history = history
        )
    }
}