package com.josechanax.wardtasktracker

// MainActivity.kt
// The screens of Ward Task Tracker, built with Jetpack Compose (Module 3: Cloud Database version).
// Screens: 1) Sign in / Create account  2) Items List  3) Add Item form  4) Item Detail with history.
// The data is stored in Cloud Firestore and each leader signs in with Firebase Authentication.
// All names and tasks used for testing are FICTIONAL sample data.

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import java.time.LocalDate

// ---------------------------------------------------------------------------
// App state
// ---------------------------------------------------------------------------

/** The screens of the app. Detail carries the Firestore id of the item being viewed. */
sealed class Screen {
    object Auth : Screen()
    object ItemsList : Screen()
    object AddItem : Screen()
    data class Detail(val itemId: String) : Screen()
}

/** Holds the signed-in person, the live list of items and the current screen. */
class AppViewModel : ViewModel() {
    val directory: Directory = buildDirectory()
    private val repo = FirebaseRepo(directory)
    private var registration: ListenerRegistration? = null

    // 'var' with mutableStateOf: when these change, the screens redraw automatically.
    var currentUser by mutableStateOf<Person?>(null)
    var screen by mutableStateOf<Screen>(Screen.Auth)
    var items by mutableStateOf<List<ActionItem>>(emptyList())
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)

    init {
        // If the person signed in earlier, Firebase remembers the account: go straight to the list.
        if (repo.currentUid() != null) {
            busy = true
            repo.loadProfile { person, error -> finishSignIn(person, error) }
        }
    }

    /** The id of the signed-in account (used to know who created an item). */
    fun uid(): String = repo.currentUid() ?: ""

    /** Signs in with an existing account. */
    fun signIn(email: String, password: String) {
        busy = true
        message = ""
        repo.signIn(email.trim(), password) { person, error -> finishSignIn(person, error) }
    }

    /** Creates a new account with a name and a calling, then signs in. */
    fun signUp(email: String, password: String, name: String, callingId: String) {
        busy = true
        message = ""
        repo.signUp(email.trim(), password, name.trim(), callingId) { person, error ->
            finishSignIn(person, error)
        }
    }

    /** Runs after sign in: shows the error, or starts listening to the cloud items. */
    private fun finishSignIn(person: Person?, error: String?) {
        busy = false
        if (person == null) {
            message = error ?: ""
            return
        }
        currentUser = person
        screen = Screen.ItemsList
        // Live query: the list updates by itself whenever the data changes in the cloud.
        registration?.remove()
        registration = repo.listenToItems(
            person.callingId,
            onChange = { list -> items = list.sortedBy { it.dueDate } },
            onError = { message = it }
        )
    }

    /** Signs out, stops listening to the cloud and clears the data on the screen. */
    fun signOut() {
        registration?.remove()
        registration = null
        repo.signOut()
        currentUser = null
        items = emptyList()
        message = ""
        screen = Screen.Auth
    }

    /** Validates the assignment and inserts a new item in Firestore. */
    fun addItem(
        title: String, ownerCallingId: String, source: MeetingType,
        days: Long, confidential: Boolean, onDone: (String?) -> Unit
    ) {
        val user = currentUser ?: return
        if (!canAssign(directory, user, ownerCallingId)) {
            onDone("You cannot assign items to that role.")
            return
        }
        repo.addItem(
            user, uid(), title, ownerCallingId, source,
            LocalDate.now().plusDays(days), confidential, onDone
        )
    }

    /** Adds a note to an item's history in Firestore. */
    fun addNote(itemId: String, note: String) {
        val user = currentUser ?: return
        repo.addNote(itemId, user.name, note) { error -> message = error ?: "" }
    }

    /** Marks an item as done in Firestore. */
    fun complete(itemId: String, note: String) {
        val user = currentUser ?: return
        repo.complete(itemId, user.name, note) { error -> message = error ?: "" }
    }

    /** Deletes an item from Firestore. */
    fun delete(itemId: String, onDone: (String?) -> Unit) {
        repo.deleteItem(itemId, onDone)
    }

    /** Stops the cloud listener when the app is closed for good. */
    override fun onCleared() {
        registration?.remove()
    }
}

/** The activity that hosts the whole app. */
class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** Starts the app: sets up the theme and shows the app content. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WardApp(vm)
                }
            }
        }
    }
}

/** Chooses which screen to show, and handles the phone's Back button. */
@Composable
fun WardApp(vm: AppViewModel) {
    val screen = vm.screen
    // Back button: Add and Detail go back to the list. On the list or the sign-in screen it closes the app.
    BackHandler(enabled = screen is Screen.AddItem || screen is Screen.Detail) {
        vm.screen = Screen.ItemsList
    }
    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        when (screen) {
            is Screen.Auth -> AuthScreen(vm)
            is Screen.ItemsList -> ItemsListScreen(vm)
            is Screen.AddItem -> AddItemScreen(vm)
            is Screen.Detail -> DetailScreen(vm, screen.itemId)
        }
    }
}

// ---------------------------------------------------------------------------
// Screen 1: Sign in / Create account
// ---------------------------------------------------------------------------

/** Lets a leader sign in, or create an account with a name and a calling. */
@Composable
fun AuthScreen(vm: AppViewModel) {
    var creating by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var callingIndex by remember { mutableIntStateOf(0) }
    var localError by remember { mutableStateOf("") }
    val callings = vm.directory.callings

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Ward Task Tracker", style = MaterialTheme.typography.headlineMedium)
        Text(
            if (creating) "Create your account" else "Sign in",
            style = MaterialTheme.typography.titleMedium
        )
        if (creating) {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Your name") }, modifier = Modifier.fillMaxWidth()
            )
            DropdownField("Your calling", callings.map { it.title }, callingIndex) { callingIndex = it }
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text("Password (at least 6 characters)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        val error = if (localError.isNotEmpty()) localError else vm.message
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        if (vm.busy) {
            Text("Please wait...")
        }
        Button(
            enabled = !vm.busy,
            onClick = {
                localError = ""
                if (email.isBlank() || password.length < 6) {
                    localError = "Enter an email and a password of at least 6 characters."
                } else if (creating && name.isBlank()) {
                    localError = "Please write your name."
                } else if (creating) {
                    vm.signUp(email, password, name, callings[callingIndex].id)
                } else {
                    vm.signIn(email, password)
                }
            }
        ) { Text(if (creating) "Create account" else "Sign in") }
        TextButton(onClick = {
            creating = !creating
            localError = ""
            vm.message = ""
        }) { Text(if (creating) "I already have an account" else "Create a new account") }
        Text("Sample and test data only. Do not enter real member information.",
            style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------
// Screen 2: Items List
// ---------------------------------------------------------------------------

/** Shows the items this person may see, with reminders and their chain of command. */
@Composable
fun ItemsListScreen(vm: AppViewModel) {
    val user = vm.currentUser ?: return
    // vm.items changes by itself when the cloud data changes, so this list always stays current.
    val visible = vm.items.filter { canSee(vm.directory, user, it) }
    val chain = vm.directory.chainOfCommand(user.callingId).joinToString(" > ") { it.title }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(user.name, style = MaterialTheme.typography.headlineSmall)
        Text(vm.directory.title(user.callingId), style = MaterialTheme.typography.titleMedium)
        Text("Chain of command: $chain", style = MaterialTheme.typography.bodySmall)
        Text("Reminders (overdue or due soon): ${remindersCount(visible)}", fontWeight = FontWeight.Bold)
        if (vm.message.isNotEmpty()) {
            Text(vm.message, color = MaterialTheme.colorScheme.error)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.screen = Screen.AddItem }) { Text("Add item") }
            OutlinedButton(onClick = { vm.signOut() }) { Text("Sign out") }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (visible.isEmpty()) {
            Text("No items for this role.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { item ->
                    ItemCard(item, vm.directory) { vm.screen = Screen.Detail(item.id) }
                }
            }
        }
    }
}

/** One card in the list. The color shows the status: red = overdue, grey = done. */
@Composable
fun ItemCard(item: ActionItem, directory: Directory, onClick: () -> Unit) {
    val label = statusLabel(item)
    val color = when (label) {
        "OVERDUE" -> MaterialTheme.colorScheme.errorContainer
        "DONE" -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = color)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("[$label] ${item.title}", fontWeight = FontWeight.Bold)
            val secret = if (item.confidential) " | confidential" else ""
            Text("Owner: ${directory.title(item.ownerCallingId)} | Due: ${item.dueDate}$secret")
            Text("From: ${item.source.label}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------------------
// Screen 3: Add Item form
// ---------------------------------------------------------------------------

/** A simple drop-down: a button that opens a menu of options. */
@Composable
fun DropdownField(label: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(options[selectedIndex])
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, text ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    onSelect(index)
                    expanded = false
                })
            }
        }
    }
}

/** A form to create a new action item for this role or a role below it (saved in the cloud). */
@Composable
fun AddItemScreen(vm: AppViewModel) {
    val user = vm.currentUser ?: return
    val ownerIds = remember(user) { vm.directory.subtree(user.callingId).toList() }
    val meetings = MeetingType.entries

    var title by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("7") }
    var ownerIndex by remember { mutableIntStateOf(0) }
    var meetingIndex by remember { mutableIntStateOf(0) }
    var confidential by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Add an action item", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = title, onValueChange = { title = it },
            label = { Text("What needs to be done?") }, modifier = Modifier.fillMaxWidth()
        )
        DropdownField("Assign to", ownerIds.map { vm.directory.title(it) }, ownerIndex) { ownerIndex = it }
        DropdownField("Came from", meetings.map { it.label }, meetingIndex) { meetingIndex = it }
        OutlinedTextField(
            value = days, onValueChange = { days = it },
            label = { Text("Due in how many days?") }, modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = confidential, onCheckedChange = { confidential = it })
            Text("Confidential")
        }
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !saving, onClick = {
                val dueDays = days.trim().toLongOrNull()
                if (title.isBlank()) {
                    error = "Please write what needs to be done."
                } else if (dueDays == null) {
                    error = "Due days must be a whole number."
                } else {
                    saving = true
                    error = ""
                    // INSERT: the item is saved in Cloud Firestore; the list updates by itself.
                    vm.addItem(
                        title.trim(), ownerIds[ownerIndex], meetings[meetingIndex], dueDays, confidential
                    ) { problem ->
                        saving = false
                        if (problem == null) vm.screen = Screen.ItemsList else error = problem
                    }
                }
            }) { Text(if (saving) "Saving..." else "Save") }
            OutlinedButton(onClick = { vm.screen = Screen.ItemsList }) { Text("Cancel") }
        }
    }
}

// ---------------------------------------------------------------------------
// Screen 4: Item Detail with history
// ---------------------------------------------------------------------------

/** Shows one item with its history; the user can add a note, mark it done, or delete it. */
@Composable
fun DetailScreen(vm: AppViewModel, itemId: String) {
    val user = vm.currentUser ?: return
    // Look up the live item each time the cloud data changes.
    val item = vm.items.firstOrNull { it.id == itemId && canSee(vm.directory, user, it) }
    var note by remember { mutableStateOf("") }
    var askDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item == null) {
            Text("Item not found. It may have been deleted.")
            Button(onClick = { vm.screen = Screen.ItemsList }) { Text("Back") }
            return@Column
        }
        Text(item.title, style = MaterialTheme.typography.headlineSmall)
        Text("Status: ${statusLabel(item)}", fontWeight = FontWeight.Bold)
        Text("Owner: ${vm.directory.title(item.ownerCallingId)}")
        Text("Due: ${item.dueDate}")
        Text("From: ${item.source.label}")
        Spacer(modifier = Modifier.height(8.dp))
        Text("History", style = MaterialTheme.typography.titleMedium)
        for (entry in item.history) {
            Text("${entry.date} | ${entry.by}: ${entry.note}")
        }
        OutlinedTextField(
            value = note, onValueChange = { note = it },
            label = { Text("Note or result") }, modifier = Modifier.fillMaxWidth()
        )
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (note.isNotBlank()) {
                    vm.addNote(item.id, note.trim())   // MODIFY: adds a line to the history in the cloud
                    note = ""
                }
            }) { Text("Add note") }
            if (item.status == Status.OPEN) {
                Button(onClick = {
                    val result = if (note.isBlank()) "Completed in the app" else note.trim()
                    vm.complete(item.id, result)       // MODIFY: status becomes DONE in the cloud
                    note = ""
                }) { Text("Mark done") }
            }
        }
        // Only the account that created the item can delete it (the Firestore rules also check this).
        if (item.createdByUid == vm.uid()) {
            OutlinedButton(onClick = { askDelete = true }) { Text("Delete item") }
        }
        OutlinedButton(onClick = { vm.screen = Screen.ItemsList }) { Text("Back to list") }
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Delete this item?") },
            text = { Text("It will be removed from the cloud database for everyone.") },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = false
                    // DELETE: removes the document from Cloud Firestore.
                    vm.delete(itemId) { problem ->
                        if (problem == null) vm.screen = Screen.ItemsList else error = problem
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } }
        )
    }
}