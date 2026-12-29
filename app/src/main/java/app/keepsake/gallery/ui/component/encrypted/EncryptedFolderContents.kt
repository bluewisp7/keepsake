package app.keepsake.gallery.ui.component.encrypted

/**
 * Project: Keepsake
 * File: EncryptedFolderContents
 *
 * What one encrypted folder shows: its subfolders and its own files. The encrypted folders have no
 * tree of their own, only the path each item carries, so the tree is worked out from those. Pure.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
data class EncryptedSubfolder(
    val path: String,
    val name: String,
    /** Files in it and in everything below it. */
    val fileCount: Int
)

data class EncryptedFolderContents<T>(val subfolders: List<EncryptedSubfolder>, val files: List<T>) {

    val isEmpty: Boolean get() = subfolders.isEmpty() && files.isEmpty()

    companion object {
        /**
         * The view of [path] (empty for the top). Subfolders go by name, files newest first, and
         * files with the same time by [nameOf], so the order never changes between two loads.
         */
        fun <T> of(
            items: List<T>,
            path: String,
            folderOf: (T) -> String,
            timeOf: (T) -> Long,
            nameOf: (T) -> String
        ): EncryptedFolderContents<T> {
            val prefix = if (path.isEmpty()) "" else "$path/"
            val subfolders = items
                .map(folderOf)
                .filter { it != path && it.startsWith(prefix) }
                .groupingBy { it.removePrefix(prefix).substringBefore('/') }
                .eachCount()
                .map { (name, count) -> EncryptedSubfolder(prefix + name, name, count) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, EncryptedSubfolder::name).thenBy { it.name })
            val files = items
                .filter { folderOf(it) == path }
                .sortedWith(compareByDescending(timeOf).thenBy(nameOf))
            return EncryptedFolderContents(subfolders, files)
        }

        /** True for [folder] itself and everything below it. */
        fun isInFolder(itemFolder: String, folder: String): Boolean =
            folder.isEmpty() || itemFolder == folder || itemFolder.startsWith("$folder/")

        /** [folders] and every folder above them, sorted, without the top. */
        fun allFolders(folders: Collection<String>): List<String> = folders
            .flatMap { folder -> generateSequence(folder, ::parentOf).takeWhile { it.isNotEmpty() } }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)

        fun parentOf(path: String): String = path.substringBeforeLast('/', missingDelimiterValue = "")

        /**
         * The folder to show for [path]: itself, or the nearest one above that still holds a file,
         * because a folder is gone once its last file has left.
         */
        fun nearestExisting(path: String, folders: Collection<String>): String {
            var candidate = path
            while (candidate.isNotEmpty() && folders.none { isInFolder(it, candidate) }) candidate = parentOf(candidate)
            return candidate
        }
    }
}
