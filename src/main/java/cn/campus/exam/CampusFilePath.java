package cn.campus.exam;

import java.io.IOException;
import java.nio.file.*;
import org.h2.store.fs.FilePathWrapper;

/** Windows can report an inaccurate ACL preflight on a redirected data directory.
 * Ask the OS for an actual write handle, without creating, truncating or writing data.
 * All other operations, including database locking, stay with H2's disk provider.
 */
public final class CampusFilePath extends FilePathWrapper {
    @Override public String getScheme() { return "campusfile"; }

    @Override public boolean canWrite() {
        if (super.canWrite()) return true;
        Path path = Path.of(getBase().toString()).toAbsolutePath().normalize();
        if (!path.getFileName().toString().endsWith(".mv.db")
                || !path.getParent().equals(Path.of("data").toAbsolutePath().normalize())
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var handle = Files.newByteChannel(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            return handle.isOpen();
        } catch (IOException | SecurityException denied) {
            return false;
        }
    }
}
