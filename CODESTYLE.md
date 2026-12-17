# codestyle

## comments

Lowercase first letter. Only for logic that isn't self-evident — business decisions, edge cases, Android API quirks, security considerations, performance trade-offs.

```kotlin
// using inSampleSize to avoid OOM on devices with limited heap
options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)

// media store requires this projection order on api 29+ — reordering breaks thumbnail loading on some devices
val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATA)

// guava hashing is blocking — must run on IO dispatcher
val hash = withContext(Dispatchers.IO) { Files.asByteSource(file).hash(Hashing.sha256()) }
```

Never comment standard operations, obvious assignments, or Compose UI declarations.

## naming

Verb + noun for functions: `loadThumbnailFromCache()`, `deleteFileFromAlbum()`, `requestStoragePermissions()`

Descriptive properties: `selectedImageUri`, `isAuthenticationRequired`, `maxThumbnailDimensionPx`

No abbreviations, no generic names (`Manager`, `Helper`, `Handler`, `Util` — use specific names instead)

## state

Sealed classes for UI state. StateFlow for all observable state. No LiveData.

## error handling

Result type for operations that can fail. Specific sealed error types per domain — do not use generic Exception as a signal.

## async

IO dispatcher for all db and file operations. Default for CPU-bound work. Never block Main.

## commits

Brief bullet points. What changed, why it changed. One logical change per commit.
Trailer on AI-assisted commits: `Assisted-by: Claude (Anthropic)`
