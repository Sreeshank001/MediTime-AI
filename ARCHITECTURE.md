# Data flow
```mermaid
flowchart TD
 CameraX --> Bitmap
 ImageOrPDF --> Bitmap
 Sample --> Bitmap
 Bitmap --> MLKit --> Lines --> Parser --> Review
 Room --> Comparison --> Review
 Review -->|explicit approval| Transaction
 Transaction --> Room --> AlarmManager
 Transaction --> EncryptedDocument
 Room --> ProfileScope --> LogisticRegression --> Insights
```
Room schema 3 and prior migrations remain unchanged. New application IDs have independent stores. A reviewed page and notes live in a Document entry. Edits use the existing optimistic concurrency and schedule regeneration logic.
