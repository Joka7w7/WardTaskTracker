# Overview

As a software engineer, I want to build applications whose data is shared safely between many people, and I
wanted to learn how a mobile app talks to a cloud database and to a sign-in service. **Ward Task Tracker** is an
Android app that helps volunteer leaders keep track of follow-ups ("action items") that come out of meetings.
In many wards and similar volunteer teams, assignments are kept on paper, in spreadsheets, or in chat messages, so
it is hard to see who agreed to do what and who has to follow up.

Every action item is attached to a calling (a role such as Primary President or Ministering Brother). Callings
form a chain of command from the bishop down to teachers and ministering brothers and sisters. A leader sees and
assigns items only for his or her own calling and the callings below it, and every item keeps a history of notes.
All names, roles, and tasks used for testing are **fictional sample data**. No real member information is used.

In this version the app is connected to **Google Firebase**: leaders create an account and sign in with email and
password (Firebase Authentication), and every item is saved in a cloud database (Cloud Firestore), so the same data
is available on any phone and the list updates by itself when the data changes in the cloud.

**How to use the app:**

1. **Sign in / Create account:** create an account with your name, your calling, an email, and a password
   (6 or more characters), or sign in if you already have one. The app remembers you the next time it opens.
2. **Items list:** shows the items you are allowed to see, the reminders count, and your chain of command. Red
   cards are overdue and grey cards are done. Try several accounts: the Bishop sees everything, the Primary
   President sees only the Primary items, and a Primary Teacher sees only the items assigned to that calling.
3. **Add item (insert):** write what needs to be done, choose who it is assigned to (your calling or one below), the
   meeting it came from, the days until it is due, and mark it confidential if needed.
4. **Item detail (retrieve and modify):** see the full history, add a note, or mark the item as done.
5. **Delete:** the person who created an item can delete it from the detail screen.

My purpose for writing this software was to learn how to use a cloud database and user authentication from an
Android app, and to move my ward task tracker from a single phone to shared, real-time data. This repository also
contains the first two steps of the project: the Kotlin console program (`kotlin-console`) and the first version of the
Android app with local sample data (earlier commits of `android-app`).

{Demo: 4-5 minute video showing the app running, the code, and the cloud database.}

[Software Demo Video](https://youtu.be/JNLBG3IuLJk)

# Cloud Database

I use **Google Firebase** on the free Spark plan. It has two services in this project:

* **Cloud Firestore** is a NoSQL document database. Data is stored in *collections* of *documents*, and each
  document is a set of key/value fields. The app reads data with queries and receives live updates through a
  snapshot listener, so a change made on one phone (or directly in the Firebase console) appears in the app right away.
* **Firebase Authentication** handles accounts with email and password, so the app never stores passwords.

**Structure of the database:**

`users/{uid}` (one document per account; the id is the Firebase Authentication user id)

| Field | Type | Meaning |
|---|---|---|
| name | string | Name of the person |
| callingId | string | Calling of the person, for example `primary` |
| email | string | Email used to sign in |

`items/{autoId}` (one document per action item)

| Field | Type | Meaning |
|---|---|---|
| title | string | What needs to be done |
| ownerCallingId | string | Calling the item is assigned to |
| visibleTo | array of strings | The owner calling and all callings above it; used to query "my items" |
| source | string | Meeting the item came from (for example `WARD_COUNCIL`) |
| dueDate | string | Due date, `YYYY-MM-DD` |
| status | string | `OPEN` or `DONE` |
| confidential | boolean | Hidden from callings that are not in the bishopric |
| createdByUid | string | Account that created it (only this account can delete it) |
| history | array of maps | Notes with `date`, `by`, and `note` |

**Database operations in the code (`FirebaseRepo.kt`):** insert (`addItem`), retrieve with a live query
(`listenToItems`, using `whereArrayContains("visibleTo", callingId)`), modify (`addNote`, `complete`), and delete
(`deleteItem`). Security rules (`firestore.rules`) allow only signed-in users and let each person read and write only
his or her own profile.

# Development Environment

I developed the app in **Android Studio** with Git and GitHub for version control, and I tested it on a physical
Android phone connected with USB debugging. The Firebase project, the Authentication users, and the Firestore data
are managed in the Firebase console.

The app is written in **Kotlin**. The screens are built with **Jetpack Compose** and Material 3, and the app state is
kept in an Android `ViewModel`. Libraries: the **Firebase BoM**, **Firebase Authentication**, and **Cloud Firestore**
(added with Gradle, plus the Google services Gradle plugin). The minimum Android version is 8.0 (API 26).

To run it yourself you need your own Firebase project, because the configuration file `google-services.json` is
private and is not included in this repository:

1. Create a Firebase project, add an Android app with this project's package name, and download `google-services.json` into the `app` folder.
2. Enable Email/Password in Authentication and create a Firestore database.
3. Publish the rules from `firestore.rules`.
4. Open the `android-app` folder in Android Studio, sync Gradle, and press Run.

# Useful Websites

* [Firebase documentation](https://firebase.google.com/docs)
* [Add Firebase to your Android project](https://firebase.google.com/docs/android/setup)
* [Cloud Firestore: get started](https://firebase.google.com/docs/firestore/quickstart)
* [Firestore: add data](https://firebase.google.com/docs/firestore/manage-data/add-data)
* [Firestore: get realtime updates](https://firebase.google.com/docs/firestore/query-data/listen)
* [Firebase Authentication on Android with email and password](https://firebase.google.com/docs/auth/android/password-auth)
* [Firestore security rules](https://firebase.google.com/docs/firestore/security/get-started)
* [Jetpack Compose documentation](https://developer.android.com/jetpack/compose)
* [Wikipedia: Cloud database](https://en.wikipedia.org/wiki/Cloud_database)

# Future Work

* Make the security rules stricter: today the app decides which items each calling sees, and the database only
  checks that the user is signed in. Add custom claims or a Cloud Function so the database itself enforces the chain of command.
* Let the bishop approve new accounts and their calling, so nobody can choose a calling that is not theirs.
* Add phone push notifications and recurring reminders (weekly, monthly, quarterly).
* Let the app work offline and show a clear "syncing" status.
* Add a date picker, search, and filters by meeting or status.
* Add calling-process tracking (recommended, approved, sustained, set apart) and extend the chain of command to the stake level.