package fr.killian.djparties.dev;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.client.audio.OggDecoder;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.dsp.MixerCore;
import fr.killian.djparties.dsp.PcmTrack;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.FileImageOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;

/**
 * Film du client : une image JPEG par image rendue (ecrites par des fils a part), l'heure de chacune, et la bande son
 * REFAITE hors ligne par le meme mixeur a partir de l'etat de la platine note a chaque image (le jeu ne peut pas
 * enregistrer sa propre sortie sonore). ffmpeg assemble le tout (voir tools/film.ps1).
 */
final class Film {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RATE = MixerCore.RATE;

    private record Frame(String name, double time) {}

    private record Logged(double time, MixState state, String loadedA, String loadedB, float gain) {}

    private final Path dir;
    private final long start = System.nanoTime();
    private final List<Frame> frames = new ArrayList<>();
    private final List<Logged> log = new ArrayList<>();
    private final ExecutorService writers = Executors.newFixedThreadPool(3);
    private final AtomicInteger pending = new AtomicInteger();
    private int counter;
    private LivePcm livePcm;
    /** Live recording is opt-in per harness; the ordinary short QA films retain their previous method. */
    void attachLiveAudio(fr.killian.djparties.client.audio.MixSession session)throws IOException{
        if(livePcm!=null)throw new IllegalStateException("Already capturing live audio");
        livePcm=new LivePcm(session,dir.resolve("audio-live.raw"));
    }
    private static final class LivePcm {
        private record Block(long time,byte[] pcm){}
        private final fr.killian.djparties.client.audio.MixSession session;
        private final Path raw;private final java.util.concurrent.ArrayBlockingQueue<Block> blocks=new java.util.concurrent.ArrayBlockingQueue<>(512);
        private volatile boolean closing,failed;private volatile long first,framesWritten;private volatile int gaps;
        private final Thread writer;
        LivePcm(fr.killian.djparties.client.audio.MixSession session,Path raw)throws IOException{
            this.session=session;this.raw=raw;
            if(Files.exists(raw))throw new IOException("Live capture output already exists");
            writer=new Thread(this::write,"djparties-film-pcm");writer.setDaemon(true);writer.start();
            session.setPcmTap((time,pcm)->{
                if(closing)return;byte[] data=new byte[pcm.remaining()*2];ByteBuffer bytes=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                while(pcm.hasRemaining())bytes.putShort(pcm.get());if(!blocks.offer(new Block(time,data)))failed=true;
            });
        }
        private void write(){
            try(var out=new java.io.BufferedOutputStream(Files.newOutputStream(raw),65536)){
                while(!closing||!blocks.isEmpty()){
                    Block b=blocks.poll(100,TimeUnit.MILLISECONDS);if(b==null)continue;
                    if(first==0)first=b.time();
                    long expected=first+Math.round(framesWritten*1e9/RATE);
                    // A long producer gap can exhaust the OpenAL queue. Preserve the resulting silence; never invent audio.
                    long lag=b.time()-expected;
                    if(lag>200_000_000L){long missing=Math.max(0,Math.round((lag-70_000_000L)*RATE/1e9));zeroes(out,missing*4);framesWritten+=missing;gaps++;}
                    out.write(b.pcm());framesWritten+=b.pcm().length/4;
                }
            }catch(Exception e){failed=true;LOGGER.error("[film] live capture failure",e);}
        }
        private static void zeroes(java.io.OutputStream out,long n)throws IOException{byte[] zeros=new byte[8192];while(n>0){int k=(int)Math.min(n,zeros.length);out.write(zeros,0,k);n-=k;}}
        void finish(Path wav,long videoFirst,double total)throws IOException,InterruptedException{
            session.setPcmTap(null);closing=true;writer.join(15000);
            if(writer.isAlive()||failed||first==0||framesWritten<1)throw new IOException("Live PCM capture incomplete");
            long duration=Math.round(total*RATE),offset=Math.round((first+70_000_000L-videoFirst)*RATE/1e9);
            // Approximate queued OpenAL latency (three 1024-frame buffers); no transport jumps or edits to the recording.
            long prefix=Math.min(duration,Math.max(0,offset)),skip=Math.max(0,-offset),available=Math.max(0,Math.min(duration-prefix,framesWritten-skip));
            if(duration<=0||duration*4>Integer.MAX_VALUE-36)throw new IOException("Invalid live duration");
            int data=(int)(duration*4);ByteBuffer header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            header.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36+data).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short)1).putShort((short)2).putInt(RATE).putInt(RATE*4).putShort((short)4).putShort((short)16).put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data);
            try(var out=new java.io.BufferedOutputStream(Files.newOutputStream(wav),65536);var in=new java.io.BufferedInputStream(Files.newInputStream(raw),65536)){
                out.write(header.array());zeroes(out,prefix*4);in.skipNBytes(skip*4);long remaining=available*4;byte[] buf=new byte[65536];while(remaining>0){int n=in.read(buf,0,(int)Math.min(remaining,buf.length));if(n<0)throw new IOException("Live PCM truncated");out.write(buf,0,n);remaining-=n;}zeroes(out,(duration-prefix-available)*4);
            }
            LOGGER.info("[film] LIVE_PCM_COMPLETE frames={} duration={} gaps={} alignmentMs={}",framesWritten,total,gaps,Math.round(offset*1000.0/RATE));
        }
    }

    Film(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
        try (var s = Files.list(dir)) {
            s.forEach(p -> p.toFile().delete());
        }
    }

    double now() {
        return (System.nanoTime() - start) / 1e9;
    }

    /** Capture l'image courante (a appeler apres le rendu du GUI). {@code mix} = etat entendu a cet instant, ou null. */
    void capture(Minecraft mc, MixState mix, String loadedA, String loadedB, float gain) {
        if (pending.get() > 10) {
            return; // les fils d'ecriture n'ont pas suivi : on saute cette image plutot que d'accumuler
        }
        double t = now();
        int[] argb;
        int w, h;
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            w = image.getWidth();
            h = image.getHeight();
            argb = image.makePixelArray();
        }
        String name = String.format("f%05d.jpg", counter++);
        frames.add(new Frame(name, t));
        log.add(new Logged(t, mix == null ? null : mix.copy(), loadedA, loadedB, mix == null ? 0f : gain));
        pending.incrementAndGet();
        writers.execute(() -> {
            try {
                BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                img.setRGB(0, 0, w, h, argb, 0, w);
                ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(0.88f);
                try (FileImageOutputStream out = new FileImageOutputStream(dir.resolve(name).toFile())) {
                    writer.setOutput(out);
                    writer.write(null, new IIOImage(img, null, null), param);
                }
                writer.dispose();
            } catch (Exception e) {
                LOGGER.error("[film] image {} non ecrite", name, e);
            } finally {
                pending.decrementAndGet();
            }
        });
    }

    /** Termine : attend les ecritures, note la liste des images (duree de chacune) et refait la bande son. */
    void finish() throws IOException, InterruptedException {
        writers.shutdown();
        writers.awaitTermination(120, TimeUnit.SECONDS);
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            double duration = i + 1 < frames.size() ? frames.get(i + 1).time() - frames.get(i).time() : 1.0;
            list.append("file '").append(frames.get(i).name()).append("'\n")
                    .append(String.format(java.util.Locale.ROOT, "duration %.4f\n", Math.max(0.001, duration)));
        }
        if (!frames.isEmpty()) {
            list.append("file '").append(frames.get(frames.size() - 1).name()).append("'\n");
        }
        Files.writeString(dir.resolve("frames.txt"), list.toString());
        double total = frames.isEmpty() ? 0 : frames.get(frames.size() - 1).time() - frames.get(0).time();
        double fps = total > 0 ? frames.size() / total : 0;
        LOGGER.info("[film] {} images en {} s ({} images/s), {} etats de platine notes", frames.size(), String.format("%.1f", total), String.format("%.1f", fps), log.size());
        if(livePcm!=null){if(frames.isEmpty())throw new IOException("No captured frames");livePcm.finish(dir.resolve("audio.wav"),start+Math.round(frames.get(0).time()*1e9),total);}
        else renderAudio(frames.isEmpty() ? 0 : frames.get(0).time(), total);
    }

    private void renderAudio(double t0, double total) throws IOException {
        if (log.isEmpty() || total <= 0) {
            return;
        }
        MixerCore core = new MixerCore();
        Map<String, PcmTrack> decoded = new HashMap<>();
        String[] loaded = {"", ""};
        int blockFrames = 2048;
        long totalFrames = (long) (total * RATE);
        float[] block = new float[blockFrames * 2];
        ByteBuffer pcm = ByteBuffer.allocate((int) (totalFrames * 4 + blockFrames * 4)).order(ByteOrder.LITTLE_ENDIAN);
        int li = 0;
        for (long f = 0; f < totalFrames; f += blockFrames) {
            double t = t0 + (double) f / RATE;
            while (li + 1 < log.size() && log.get(li + 1).time() <= t) {
                li++;
            }
            Logged entry = log.get(li);
            if (entry.state() == null) {
                java.util.Arrays.fill(block, 0f);
                for (float v : block) {
                    pcm.putShort((short) 0);
                }
                continue;
            }
            String[] want = {entry.loadedA(), entry.loadedB()};
            for (int i = 0; i < 2; i++) {
                if (!want[i].equals(loaded[i])) {
                    loaded[i] = want[i];
                    PcmTrack track = want[i].isEmpty() ? null : decoded.computeIfAbsent(want[i], id -> {
                        try {
                            return OggDecoder.decode(AudioCache.file(id));
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    });
                    core.voice(i).queueTrack(want[i], track);
                }
            }
            core.setState(entry.state());
            core.render(block, blockFrames, entry.gain());
            for (float v : block) {
                pcm.putShort((short) Math.max(-32768, Math.min(32767, Math.round(v * 32767f))));
            }
        }
        pcm.flip();
        byte[] data = new byte[pcm.remaining()];
        pcm.get(data);
        Files.write(dir.resolve("audio.wav"), wav(data));
        LOGGER.info("[film] bande son : {} s", String.format("%.1f", data.length / 4.0 / RATE));
    }

    private static byte[] wav(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data.length).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
        h.putInt(16).putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16);
        h.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data.length);
        out.write(h.array());
        out.write(data);
        return out.toByteArray();
    }
}
