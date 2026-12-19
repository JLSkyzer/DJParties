package fr.killian.djparties.download;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Lance un programme externe sans shell (les arguments ne sont jamais interpretes), avec delai et taille de sortie bornes. */
final class ProcessRunner {
    record Result(int exitCode, byte[] stdout, String stderrTail) {
        String stdoutText() {
            return new String(stdout, StandardCharsets.UTF_8);
        }
    }

    static Result run(List<String> command, Duration timeout, int maxStdoutBytes) throws DownloadException {
        return run(command, timeout, maxStdoutBytes, null);
    }

    /** Comme {@link #run(List, Duration, int)}, et {@code onLine} recoit chaque ligne de stdout des qu'elle est ecrite (suivi d'avancement). */
    static Result run(List<String> command, Duration timeout, int maxStdoutBytes, java.util.function.Consumer<String> onLine)
            throws DownloadException {
        Process process;
        try {
            process = new ProcessBuilder(command).start();
        } catch (IOException e) {
            throw new DownloadException(DownloadException.TOOL_MISSING, command.get(0), e);
        }
        try {
            process.getOutputStream().close();
            StringBuilder err = new StringBuilder();
            Thread errThread = new Thread(() -> drainTail(process.getErrorStream(), err), "djparties-stderr");
            errThread.setDaemon(true);
            errThread.start();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread outThread = new Thread(() -> {
                try (InputStream in = process.getInputStream()) {
                    byte[] buf = new byte[65536];
                    StringBuilder line = new StringBuilder();
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (out.size() + n > maxStdoutBytes) {
                            process.destroyForcibly();
                            return;
                        }
                        out.write(buf, 0, n);
                        if (onLine != null) {
                            for (char c : new String(buf, 0, n, StandardCharsets.UTF_8).toCharArray()) {
                                if (c == '\n' || c == '\r') {
                                    if (line.length() > 0) {
                                        onLine.accept(line.toString());
                                        line.setLength(0);
                                    }
                                } else if (line.length() < 500) {
                                    line.append(c);
                                }
                            }
                        }
                    }
                } catch (IOException ignored) {
                    // processus tue : fin normale de la lecture
                }
            }, "djparties-stdout");
            outThread.setDaemon(true);
            outThread.start();

            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new DownloadException(DownloadException.TIMEOUT, String.join(" ", command.subList(0, 1)));
            }
            outThread.join(5000);
            errThread.join(5000);
            synchronized (err) {
                return new Result(process.exitValue(), out.toByteArray(), err.toString());
            }
        } catch (IOException e) {
            throw new DownloadException(DownloadException.FAILED, "io", e);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new DownloadException(DownloadException.FAILED, "interrompu", e);
        }
    }

    /** Garde les 4 derniers Ko de stderr : de quoi diagnostiquer sans tout conserver. */
    private static void drainTail(InputStream in, StringBuilder tail) {
        try (in) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                synchronized (tail) {
                    tail.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    if (tail.length() > 4096) {
                        tail.delete(0, tail.length() - 4096);
                    }
                }
            }
        } catch (IOException ignored) {
            // fin du processus
        }
    }

    private ProcessRunner() {}
}
