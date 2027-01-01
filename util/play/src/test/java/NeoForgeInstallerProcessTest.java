/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NeoForgeInstallerProcessTest {
    @TempDir Path temporary;

    @Test void rejectsFailedInstallerExit() throws Exception {
        assertThrows(IllegalArgumentException.class,
            () -> NeoForgeServerPreparation.install(command("fail", temporary.resolve("unused")), temporary));
    }

    @Test void interruptionKillsOwnedInstaller() throws Exception {
        Path pidFile = temporary.resolve("interrupted.pid");
        AtomicReference<Throwable> result = new AtomicReference<>();
        List<String> command = command("sleep", pidFile);
        Thread worker = Thread.ofPlatform().start(() -> {
            try { NeoForgeServerPreparation.install(command, temporary); }
            catch (Exception error) { result.set(error); }
        });
        try {
            long pid = awaitPid(pidFile);
            worker.interrupt();
            worker.join(10_000);
            assertFalse(worker.isAlive());
            assertInstanceOf(InterruptedException.class, result.get());
            await(() -> !ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
        } finally {
            worker.interrupt();
            worker.join(10_000);
            killFixture(pidFile);
        }
    }

    @Test void terminatingLauncherKillsItsOwnedInstaller() throws Exception {
        Path pidFile = temporary.resolve("shutdown.pid");
        List<String> child = command("sleep", pidFile);
        Process parent = new ProcessBuilder(child.get(0), "-cp", child.get(2), FixtureProcess.class.getName(),
            "parent", child.get(0), child.get(2), pidFile.toString()).redirectErrorStream(true)
            .redirectOutput(temporary.resolve("parent.log").toFile()).start();
        try {
            long pid = awaitPid(pidFile);
            parent.destroy();
            assertTrue(parent.waitFor(10, TimeUnit.SECONDS));
            await(() -> !ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
        } finally {
            if (parent.isAlive()) parent.destroyForcibly();
            killFixture(pidFile);
        }
    }

    private List<String> command(String mode, Path pidFile) throws Exception {
        String classpath = Path.of(FixtureProcess.class.getProtectionDomain().getCodeSource().getLocation().toURI())
            + System.getProperty("path.separator")
            + Path.of(NeoForgeServerPreparation.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", classpath,
            FixtureProcess.class.getName(), mode, pidFile.toString());
    }

    private long awaitPid(Path path) throws Exception {
        await(() -> path.toFile().length() > 0);
        return Long.parseLong(Files.readString(path));
    }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(20);
        assertTrue(condition.getAsBoolean(), "Fixture did not reach the expected process boundary");
    }

    private void killFixture(Path pidFile) throws Exception {
        if (pidFile.toFile().length() == 0) return;
        ProcessHandle.of(Long.parseLong(Files.readString(pidFile))).ifPresent(process -> process.destroyForcibly());
    }

    public static final class FixtureProcess {
        private FixtureProcess() {}
        public static void main(String[] args) throws Exception {
            if (args[0].equals("fail")) {
                System.exit(7);
            } else if (args[0].equals("parent")) {
                NeoForgeServerPreparation.install(List.of(args[1], "-cp", args[2], FixtureProcess.class.getName(),
                    "sleep", args[3]), Path.of(args[3]).getParent());
            } else {
                Files.writeString(Path.of(args[1]), Long.toString(ProcessHandle.current().pid()));
                Thread.sleep(60_000);
            }
        }
    }
}
