# SciWrite Lab

A bilingual-ready Android learning workspace for scientific writing and science communication.

## Learning path (8 weeks)
1. Science communication foundations
2. Research and source verification
3. Feature article writing
4. Science news writing
5. Opinion editorial writing
6. Editing and style
7. Publishing ethics and accuracy
8. Capstone portfolio

## Included in this first Android build
- Eight-week curriculum with lesson pages and completion tracking.
- Three writing formats: feature article, science news, and opinion editorial.
- Local draft editor with on-device draft persistence.
- A basic structural review for title, word count, paragraph structure, and references.
- Learner portfolio progress screen.

## Important scope notes
The current review is a local heuristic, not a generative AI editor or scientific fact checker. Drafts are stored on the device. No account system, cloud sync, instructor console, external publishing integration, or institution-issued certificate is included yet. A certificate displayed by this app is self-issued by SciWrite Lab and is not affiliated with The Petri Dish or an international accreditor.

## Build
GitHub Actions workflow: `.github/workflows/sciwrite-android.yml`

The workflow runs unit tests, assembles the Android debug APK, verifies the APK, and uploads it as the `SciWrite-Lab-debug-apk` artifact.
