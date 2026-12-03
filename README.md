# StudyTube 🎓📺


**StudyTube** is a clean, distraction-free Android app connected directly to YouTube's official ecosystem. Built for students and learners, it provides a familiar YouTube-like experience while strictly filtering for educational content—with no Shorts, no comments, no entertainment feeds, and **no custom database**.

---

## ✨ Key Features

- **Strict 3-Layer Educational Filter:**
  - **Curated Home Feed:** Loads lectures and tutorials directly from trusted educational channels.
  - **API-Level Filtering:** Locks searches to YouTube's Education category (`videoCategoryId=27`), safe search, and full-length videos (4+ minutes) to automatically exclude Shorts.
  - **Distraction Blocker:** Filters out mislabeled vlogs, gaming, memes, music videos, and clickbait before they appear on screen.
- **Zero Custom Database:** 100% powered by the official **YouTube Data API v3** and **YouTube IFrame Player**—no Firebase or external backend required.
- **YouTube-Style Material 3 UI:** Dark and light mode support, subject quick-filter chips, distraction-free video player, and familiar bottom navigation (`Home`, `Subscriptions`, `You`).
- **YouTube Account Sign-In:** Optional Google OAuth 2.0 sign-in to access personal subscriptions, liked study videos, and saved playlists, plus full guest browsing.
- **Direct Creator Support:** Built-in WhatsApp button to connect directly with the developer.

---

## 🛠️ Tech Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose & Material 3
- **APIs:** YouTube Data API v3 & Google Sign-In (OAuth 2.0)
- **Video Player:** Android WebView (`youtube-nocookie.com` embed)

---

## 🚀 Setup for Developers

To build this project locally in **Android Studio**:

1. Create a free project in [Google Cloud Console](https://console.cloud.google.com/) and enable **YouTube Data API v3**.
2. Generate a **YouTube Data API v3 Key** and an **Android OAuth 2.0 Client ID** (with *Custom URI Scheme* enabled).
3. Add both credentials to your local `local.properties` file:
   ```properties
   
