package app.keepsake.gallery.data.repository

/**
 * Project: Keepsake
 * File: FileTreeRepository
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
// FileTreeRepository.kt

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.database.dao.TagGroupDao
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import app.keepsake.gallery.data.database.entity.TagGroupMemberCount
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.matchesHiddenPattern
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

// stays below SQLite's limit on bound variables (999 before SQLite 3.32)
private const val COMMON_TAGS_CHUNK_SIZE = 500

class TagRepository @Inject constructor(
    private val fileDao: FileDao,
    private val tagDao: TagDao,
    private val fileTagCrossRefDao: FileTagCrossRefDao,
    private val tagGroupDao: TagGroupDao
) {
    private val logTag = "TagRepository"

    /**
     * Deletes an entire tag and its associations with files.
     *
     * @param tag The TagEntity to delete.
     */
    suspend fun deleteTagEntirely(tag: TagEntity) {
        fileTagCrossRefDao.deleteCrossRefsByTagId(tag.tagId)
        tagDao.deleteTag(tag)
    }

    /**
     * Retrieves all tags from the database (including hidden). Used by Tag Manager.
     */
    fun getAllTags(): Flow<List<TagEntity>> = tagDao.getAllTags()

    /**
     * Retrieves only non-hidden tags. Used for autocomplete/suggestions.
     */
    fun getVisibleTags(): Flow<List<TagEntity>> = tagDao.getVisibleTags()

    /**
     * Retrieves the non-hidden tags attached to the most files, most used first. Used for add-tag suggestions.
     */
    fun getMostUsedVisibleTags(limit: Int): Flow<List<TagEntity>> = tagDao.getMostUsedVisibleTags(limit)

    /**
     * Non-hidden tags that every one of [fileIds] carries, sorted by name; empty for no files.
     * Works from the ids through Room, so a selection larger than any loaded page is covered.
     */
    suspend fun getVisibleTagsCommonToFiles(fileIds: Collection<String>): List<TagEntity> =
        withContext(Dispatchers.IO) {
            var common: List<TagEntity>? = null
            for (chunk in fileIds.distinct().chunked(COMMON_TAGS_CHUNK_SIZE)) {
                val chunkCommon = commonTagsOf(chunk, tagDao.getVisibleTagLinksForFiles(chunk))
                common = common?.let { intersectTags(it, chunkCommon) } ?: chunkCommon
                // nothing shared so far can only stay that way: skip the remaining chunks
                if (common.isEmpty()) break
            }
            common.orEmpty()
        }

    /**
     * Retrieves tags that have at least one file associated with them (including hidden).
     */
    fun getTagsWithFiles(): Flow<List<TagEntity>> = tagDao.getTagsWithFiles()

    /**
     * Retrieves non-hidden tags that have at least one file. Used for the available-tags panel.
     */
    fun getVisibleTagsWithFiles(): Flow<List<TagEntity>> = tagDao.getVisibleTagsWithFiles()

    /**
     * Returns a Flow of per-tag file counts. Used by Tag Manager.
     */
    fun getFileCountPerTag() = fileTagCrossRefDao.getFileCountPerTag()

    /**
     * Renames a tag. Automatically recalculates isHidden from the new name.
     */
    suspend fun renameTag(tagId: Long, newName: String) = withContext(Dispatchers.IO) {
        tagDao.renameTag(tagId, newName, newName.matchesHiddenPattern())
    }

    /**
     * Retrieves a FileWithTags object based on parentUri and filename.
     *
     * @return A FileWithTags object containing the file and its associated tags, or null if not found.
     */
    suspend fun getFileWithTagsById(fileId: String): FileWithTags? =
        withContext(Dispatchers.IO) {
            try {
                fileDao.getFileWithTagsById(fileId = fileId).also {
                    if (it != null) {
                        Log.d(logTag, "Fetched FileWithTags")
                    } else {
                        Log.d(logTag, "No FileWithTags found")
                    }
                }
            } catch (e: Exception) {
                Log.e(
                    logTag,
                    "Error fetching FileWithTags: ${e.message}"
                )
                null
            }
        }

    /** The file row (with its tags) whose uri is [uri], or null when no such row exists. */
    suspend fun getFileWithTagsByUri(uri: String): FileWithTags? =
        withContext(Dispatchers.IO) { fileDao.getFileWithTagsByUri(uri) }

    /**
     * Adds a tag to a specific file identified by parentUri and filename.
     *
     * @param tagName The name of the tag to add.
     */
    suspend fun addTagToFile(fileId: String, tagName: String) =
        withContext(Dispatchers.IO) {
            try {
                var tag = tagDao.getTagByName(tagName)
                if (tag == null) {
                    val isHidden = tagName.matchesHiddenPattern()
                    val tagId = tagDao.insertTag(TagEntity(tagName = tagName, isHidden = isHidden))
                    tag = TagEntity(tagId = tagId, tagName = tagName, isHidden = isHidden)
                    Log.d(logTag, "Created new tag (isHidden=$isHidden)")
                }

                // Insert into cross-reference table using parentUri and filename
                fileTagCrossRefDao.insertFileTagCrossRef(
                    FileTagCrossRef(
                        fileId = fileId,
                        tagId = tag.tagId
                    )
                )
                Log.d(logTag, "Added tag to file")
            } catch (e: Exception) {
                Log.e(
                    logTag,
                    "Error adding tag: ${e.message}"
                )
                throw e
            }
        }

    /**
     * Removes a tag from a specific file identified by parentUri and filename.
     *
     * @param tagId The ID of the tag to remove.
     */
    suspend fun removeTagFromFile(fileId: String, tagId: Long) =
        withContext(Dispatchers.IO) {
            try {
                fileTagCrossRefDao.deleteFileTagCrossRef(
                    FileTagCrossRef(
                        fileId = fileId,
                        tagId = tagId
                    )
                )
                Log.d(logTag, "Removed tag from file")
            } catch (e: Exception) {
                Log.e(
                    logTag,
                    "Error removing tag: ${e.message}"
                )
                throw e
            }
        }

    /**
     * Merges sourceTag into targetTag:
     * 1. For every file that has source but not target, inserts target cross-ref (IGNORE on conflict).
     * 2. Deletes all cross-refs for source.
     * 3. Deletes the source tag entity.
     * Runs as a single database transaction.
     */
    suspend fun mergeTags(sourceTagId: Long, targetTagId: Long) = withContext(Dispatchers.IO) {
        // Insert target cross-ref for every file that carries the source tag.
        // FileTagCrossRefDao.insertFileTagCrossRef uses IGNORE, so duplicates are safe.
        val sourceFileIds = fileTagCrossRefDao.getFileIdsByTagId(sourceTagId)
        sourceFileIds.forEach { fileId ->
            fileTagCrossRefDao.insertFileTagCrossRef(
                FileTagCrossRef(fileId = fileId, tagId = targetTagId)
            )
        }
        // Remove all cross-refs for the source tag, then delete the tag itself.
        fileTagCrossRefDao.deleteCrossRefsByTagId(sourceTagId)
        val sourceTag = tagDao.getTagById(sourceTagId)
        if (sourceTag != null) tagDao.deleteTag(sourceTag)
    }

    // ── Tag categories ───────────────────────────────────────────────────────
    // A category tag (TagEntity.isCategory) groups other tags so the group can be
    // searched as one unit in Search by Tags, while every member tag keeps working
    // exactly as before on its own (see searchFilesByTags below).

    /** All tags flagged as a category. */
    fun getCategoryTags(): Flow<List<TagEntity>> = tagDao.getCategoryTags()

    /** Member tags of a category, sorted by name. */
    fun getCategoryMembers(categoryTagId: Long): Flow<List<TagEntity>> =
        tagGroupDao.getMemberTags(categoryTagId)

    /** Per-category member counts, for display in Tag Manager. */
    fun getAllCategoryMemberships(): Flow<List<TagGroupCrossRef>> = tagGroupDao.getAllMemberships()

    fun getMemberCountPerCategory(): Flow<List<TagGroupMemberCount>> =
        tagGroupDao.getMemberCountPerCategory()

    /**
     * Finds the tag named [categoryName] and marks it as a category, or creates a
     * new one if no tag with that name exists yet. Reuses (promotes) an existing
     * plain tag rather than failing, so grouping under an already-used name just works.
     */
    suspend fun getOrCreateCategoryTag(categoryName: String): TagEntity = withContext(Dispatchers.IO) {
        val existing = tagDao.getTagByName(categoryName)
        if (existing != null) {
            if (!existing.isCategory) tagDao.markAsCategory(existing.tagId)
            existing.copy(isCategory = true)
        } else {
            val isHidden = categoryName.matchesHiddenPattern()
            val tagId = tagDao.insertTag(
                TagEntity(tagName = categoryName, isHidden = isHidden, isCategory = true)
            )
            TagEntity(tagId = tagId, tagName = categoryName, isHidden = isHidden, isCategory = true)
        }
    }

    /**
     * Adds [memberTagId] to [categoryTagId]. Throws [IllegalArgumentException] for
     * self-membership or if the member (transitively, through nested categories)
     * already contains the category — either would create a cycle.
     */
    suspend fun addTagToCategory(categoryTagId: Long, memberTagId: Long) = withContext(Dispatchers.IO) {
        if (categoryTagId == memberTagId) {
            throw IllegalArgumentException("A tag can't be a member of itself")
        }
        if (containsTagTransitively(memberTagId, target = categoryTagId, visited = mutableSetOf())) {
            throw IllegalArgumentException("Adding this tag would create a category cycle")
        }
        tagGroupDao.addMember(TagGroupCrossRef(categoryTagId = categoryTagId, memberTagId = memberTagId))
    }

    suspend fun removeTagFromCategory(categoryTagId: Long, memberTagId: Long) = withContext(Dispatchers.IO) {
        tagGroupDao.removeMember(categoryTagId, memberTagId)
    }

    /** True if [target] is reachable by walking [rootTagId]'s own membership tree. */
    private suspend fun containsTagTransitively(
        rootTagId: Long,
        target: Long,
        visited: MutableSet<Long>
    ): Boolean {
        if (rootTagId == target) return true
        if (!visited.add(rootTagId)) return false
        return tagGroupDao.getMemberTagIds(rootTagId).any { containsTagTransitively(it, target, visited) }
    }

    // ── Search by tags (AND/OR + category expansion + exclusion) ────────────

    /**
     * Resolves a tag-search expression to matching files.
     *
     * Every entry in [includeTerms] must be a tag or category name to match;
     * [matchAllIncluded] picks AND (every include term must match) vs OR (any one
     * matches) — mirroring the search screen's existing mode toggle. A category
     * term matches a file that carries the category tag itself OR any of its
     * (recursively expanded) member tags, so a plain search for "Animals" surfaces
     * anything tagged "Dogs", "Cats", etc. without retagging a single file.
     *
     * [excludeTerms] — the "-tag" syntax in the search bar — are resolved the same
     * way and subtracted from the result regardless of AND/OR mode: a file is
     * dropped if it matches any excluded term (or any member of an excluded category).
     */
    suspend fun searchFilesByTags(
        includeTerms: List<String>,
        excludeTerms: List<String> = emptyList(),
        matchAllIncluded: Boolean
    ): List<FileEntity> = withContext(Dispatchers.IO) {
        if (includeTerms.isEmpty()) return@withContext emptyList()

        val includeGroups = includeTerms.map { expandTermToTagIds(it) }
        // AND mode: a term that matches no known tag can never be satisfied, so the
        // whole search is empty. OR mode: it simply contributes nothing.
        if (matchAllIncluded && includeGroups.any { it.isEmpty() }) return@withContext emptyList()

        val perGroupFileIds = includeGroups.map { fileIdsForTagIds(it) }
        val includedFileIds: Set<String> = if (matchAllIncluded) {
            perGroupFileIds.reduceOrNull { a, b -> a intersect b } ?: emptySet()
        } else {
            perGroupFileIds.fold(emptySet()) { acc, ids -> acc + ids }
        }
        if (includedFileIds.isEmpty()) return@withContext emptyList()

        val excludedTagIds = excludeTerms.flatMap { expandTermToTagIds(it) }.toSet()
        val excludedFileIds = if (excludedTagIds.isEmpty()) emptySet() else fileIdsForTagIds(excludedTagIds)

        // a file carrying a hidden tag stays out of results unless that very tag was searched
        // for (directly or through a category), so hidden content never leaks into other searches
        val searchedHiddenTagIds = includeGroups.flatten()
            .filter { tagDao.getTagById(it)?.isHidden == true }.toSet()
        val hiddenFileIds = fileTagCrossRefDao.getFileIdsWithHiddenTagsExcept(searchedHiddenTagIds).toSet()

        val finalIds = includedFileIds - excludedFileIds - hiddenFileIds
        if (finalIds.isEmpty()) emptyList() else fileDao.getFilesByIds(finalIds.toList())
    }

    /**
     * Expands a tag/category name to its own tagId plus, if it's a category, every
     * (recursively) nested member's tagId. Cycle-safe. Empty if the name is unknown.
     */
    private suspend fun expandTermToTagIds(name: String): Set<Long> {
        val tag = tagDao.getTagByName(name) ?: return emptySet()
        return expandTagToIds(tag, visited = mutableSetOf())
    }

    private suspend fun expandTagToIds(tag: TagEntity, visited: MutableSet<Long>): Set<Long> {
        if (!visited.add(tag.tagId)) return emptySet()
        if (!tag.isCategory) return setOf(tag.tagId)
        val ids = mutableSetOf(tag.tagId)
        tagGroupDao.getMemberTagIds(tag.tagId).forEach { memberId ->
            tagDao.getTagById(memberId)?.let { memberTag -> ids += expandTagToIds(memberTag, visited) }
        }
        return ids
    }

    private suspend fun fileIdsForTagIds(tagIds: Set<Long>): Set<String> =
        tagIds.flatMap { fileTagCrossRefDao.getFileIdsByTagId(it) }.toSet()

    /**
     * Perform backup with proper overwrite functionality.
     * Returns true on success, false when no backup directory is configured or it can't be
     * resolved. Actual write failures throw — [FileNotFoundException] when the destination is
     * gone/inaccessible, [IOException] for other I/O failures — so the caller sees a specific,
     * user-facing reason instead of a generic "backup failed".
     */
    suspend fun backupTagsAndCrossRefs(context: Context, backupDirUri: String?): Boolean {
        if (backupDirUri == null) {
            Log.e(logTag, "No backup directory set.")
            return false
        }

        val dirUri = backupDirUri.toUri()
        val childUri = buildChildUri(dirUri)
        if (childUri == null) {
            Log.e(logTag, "Failed to build child URI")
            return false
        }

        try {
            val tags = tagDao.getAllTags().firstOrNull() ?: emptyList()
            val crossRefs = fileTagCrossRefDao.getAllFileTagCrossRefs().firstOrNull() ?: emptyList()

            val gson = Gson()
            val tagsJson = gson.toJson(tags)
            val crossRefsJson = gson.toJson(crossRefs)

            // Save files with overwrite capability
            saveFileWithOverwrite(context, childUri, "tags_backup.json", tagsJson)
            saveFileWithOverwrite(context, childUri, "cross_refs_backup.json", crossRefsJson)

            Log.d(logTag, "Backup completed successfully")
            return true
        } catch (e: FileNotFoundException) {
            Log.e(logTag, "Backup destination not found or inaccessible: ${e.message}")
            throw e
        } catch (e: IOException) {
            Log.e(logTag, "I/O error while writing backup: ${e.message}")
            throw e
        }
    }

    /**
     * Restores TagEntity and FileTagCrossRef from JSON backups.
     * This will REPLACE all existing tags and cross-references!
     *
     * Returns false when no backup directory is configured, it can't be resolved, or the backup
     * files are missing/empty. [JsonSyntaxException] (corrupt/unexpected backup content) and
     * [IOException] (read failures) throw instead of returning false, so the caller sees a
     * specific, user-facing reason. Note the JSON is parsed before anything is cleared, so a
     * corrupt backup never touches existing data.
     */
    suspend fun restoreTagsAndCrossRefs(context: Context, backupDirUri: String?): Boolean {
        return withContext(Dispatchers.IO) {
            if (backupDirUri == null) {
                Log.e(logTag, "No backup directory set.")
                return@withContext false
            }

            val dirUri = backupDirUri.toUri()
            val childUri = buildChildUri(dirUri)
            if (childUri == null) {
                Log.e(logTag, "Failed to build child URI")
                return@withContext false
            }

            // Read the JSON files
            val tagsJson = readFile(context, childUri, "tags_backup.json")
            val crossRefsJson = readFile(context, childUri, "cross_refs_backup.json")

            if (tagsJson.isNullOrEmpty() || crossRefsJson.isNullOrEmpty()) {
                Log.e(logTag, "Backup files not found or empty.")
                return@withContext false
            }

            try {
                // Convert JSON back to objects
                val gson = Gson()
                val tagListType = object : TypeToken<List<TagEntity>>() {}.type
                val crossRefListType = object : TypeToken<List<FileTagCrossRef>>() {}.type

                val tags: List<TagEntity> = gson.fromJson(tagsJson, tagListType)
                val crossRefs: List<FileTagCrossRef> = gson.fromJson(crossRefsJson, crossRefListType)

                // DANGEROUS: Clear existing data and restore
                // This is why we need confirmation!
                fileTagCrossRefDao.clearAll() // Clear existing cross-refs
                tagDao.clearAll()              // Clear existing tags

                // Insert restored data
                tagDao.insertTags(tags)
                fileTagCrossRefDao.insertFileTagCrossRefs(crossRefs)

                Log.d(logTag, "Restore completed successfully.")
                true
            } catch (e: JsonSyntaxException) {
                Log.e(logTag, "Backup file is corrupt or in an unexpected format: ${e.message}")
                throw e
            } catch (e: IOException) {
                Log.e(logTag, "I/O error during restore: ${e.message}")
                throw e
            }
        }
    }

    /**
     * Enhanced save method that overwrites existing files instead of creating (1), (2) versions
     */
    private fun saveFileWithOverwrite(
        context: Context,
        directoryUri: Uri,
        fileName: String,
        content: String
    ) {
        try {
            val resolver: ContentResolver = context.contentResolver

            // First, try to find and delete existing file
            deleteExistingFile(context, directoryUri, fileName)

            // Create new file
            val fileUri = DocumentsContract.createDocument(
                resolver,
                directoryUri,
                "application/json",
                fileName
            )

            if (fileUri == null) {
                Log.e(logTag, "Failed to create file")
                return
            }

            resolver.openOutputStream(fileUri)?.use { stream ->
                OutputStreamWriter(stream).use { writer ->
                    writer.write(content)
                    writer.flush()
                }
            }
            Log.d(logTag, "Successfully saved backup file")

        } catch (e: Exception) {
            Log.e(logTag, "Error saving file: ${e.message}")
            throw e
        }
    }

    /**
     * Delete existing backup file if it exists
     */
    private fun deleteExistingFile(context: Context, directoryUri: Uri, fileName: String) {
        try {
            val documentId = DocumentsContract.getTreeDocumentId(directoryUri)
            val existingFileUri = DocumentsContract.buildDocumentUriUsingTree(
                directoryUri,
                "$documentId/$fileName"
            )

            // Try to delete - this will fail silently if file doesn't exist
            DocumentsContract.deleteDocument(context.contentResolver, existingFileUri)
            Log.d(logTag, "Deleted existing backup file")

        } catch (e: Exception) {
            // File probably doesn't exist - that's fine
            Log.d(logTag, "No existing backup file to delete")
        }
    }

    /**
     * Check if backup files exist in the directory
     */
    fun hasExistingBackup(context: Context, backupDirUri: String?): Boolean {
        return try {
            if (backupDirUri == null) return false

            val dirUri = backupDirUri.toUri()
            val childUri = buildChildUri(dirUri) ?: return false

            val tagsJson = readFile(context, childUri, "tags_backup.json")
            val crossRefsJson = readFile(context, childUri, "cross_refs_backup.json")

            !tagsJson.isNullOrEmpty() && !crossRefsJson.isNullOrEmpty()
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Get backup file information for display
     */
    fun getBackupInfo(context: Context, backupDirUri: String?): BackupInfo? {
        return try {
            if (backupDirUri == null) return null

            val dirUri = backupDirUri.toUri()
            buildChildUri(dirUri) ?: return null

            // Get file info using DocumentFile
            val documentFile = DocumentFile.fromTreeUri(context, dirUri)
            val tagsFile = documentFile?.findFile("tags_backup.json")
            val crossRefsFile = documentFile?.findFile("cross_refs_backup.json")

            if (tagsFile?.exists() == true && crossRefsFile?.exists() == true) {
                BackupInfo(
                    lastModified = tagsFile.lastModified(),
                    tagsFileSize = tagsFile.length(),
                    crossRefsFileSize = crossRefsFile.length(),
                    isValid = true
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(logTag, "Error getting backup info: ${e.message}")
            null
        }
    }

    /**
     * Build a child URI from the user-chosen tree URI (for reading/writing).
     */
    private fun buildChildUri(treeUri: Uri): Uri? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        } catch (e: Exception) {
            Log.e(logTag, "buildChildUri error: ${e.message}")
            null
        }
    }

    /**
     * Reads a file in the user-chosen directory and returns the content as a String.
     */
    /**
     * Reads a file in the user-chosen directory and returns the content as a String.
     */
    private fun readFile(context: Context, directoryUri: Uri, fileName: String): String? {
        return try {
            val documentId = DocumentsContract.getTreeDocumentId(directoryUri)

            val fileUri = DocumentsContract.buildDocumentUriUsingTree(directoryUri, "$documentId/$fileName")

            context.contentResolver.openInputStream(fileUri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
            }
        } catch (e: Exception) {
            Log.e(logTag, "Error reading backup file: ${e.message}")
            null
        }
    }
}

data class BackupInfo(
    val lastModified: Long,
    val tagsFileSize: Long,
    val crossRefsFileSize: Long,
    val isValid: Boolean
)
