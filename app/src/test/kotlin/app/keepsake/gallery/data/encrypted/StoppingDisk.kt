package app.keepsake.gallery.data.encrypted

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile

/** Stands for the process dying: an Error, so no code that handles failures gets to tidy up. */
class SimulatedCrash : Error("stopped here")

/**
 * A disk that stops before change number [stopAt], counted from 0, and refuses everything after,
 * as a killed process would. A write can also stop halfway through the file.
 */
class StoppingDisk(private val stopAt: Int) : EncryptedDisk() {

    private var changes = 0
    private var isStopped = false

    /** Counts one more change; call it for changes elsewhere, such as in the database. */
    fun step() {
        if (isStopped || changes++ == stopAt) {
            isStopped = true
            throw SimulatedCrash()
        }
    }

    override fun write(target: File, content: (OutputStream) -> Unit) {
        step()
        super.write(target, content)
        try {
            step()
        } catch (crash: SimulatedCrash) {
            RandomAccessFile(target, "rw").use { it.setLength(it.length() / 2) }
            throw crash
        }
    }

    override fun reserve(target: File): Boolean {
        step()
        return super.reserve(target)
    }

    override fun rename(source: File, target: File) {
        step()
        super.rename(source, target)
    }

    override fun delete(file: File): Boolean {
        step()
        return super.delete(file)
    }

    override fun setLastModified(file: File, time: Long) {
        step()
        super.setLastModified(file, time)
    }

    override fun syncFolder(folder: File) {
        step()
        super.syncFolder(folder)
    }

    companion object {
        /** Runs [scenario] stopped at every change it makes, until it gets through; returns how many there were. */
        inline fun forEveryStop(scenario: (disk: StoppingDisk, stopAt: Int) -> Unit): Int {
            var stopAt = 0
            while (true) {
                val disk = StoppingDisk(stopAt)
                scenario(disk, stopAt)
                if (!disk.hasStopped()) return stopAt
                stopAt++
            }
        }
    }

    fun hasStopped(): Boolean = isStopped
}
