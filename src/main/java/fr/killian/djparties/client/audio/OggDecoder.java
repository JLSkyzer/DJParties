package fr.killian.djparties.client.audio;

import fr.killian.djparties.dsp.PcmTrack;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Decode un fichier Ogg Vorbis en PCM 16 bits stereo avec STB Vorbis (deja livre avec Minecraft).
 * On lit par morceaux avec open/close plutot que {@code stb_vorbis_decode_memory} : cette derniere rend un tampon alloue par
 * le malloc de stb que LWJGL ne sait pas liberer (liberer avec son allocateur plante la JVM de facon aleatoire, constate).
 */
public final class OggDecoder {
    private static final int CHUNK_FRAMES = 8192;

    public static PcmTrack decode(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer mem = MemoryUtil.memAlloc(bytes.length);
        ShortBuffer chunk = MemoryUtil.memAllocShort(CHUNK_FRAMES * 2);
        long handle = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            mem.put(bytes).flip();
            IntBuffer error = stack.mallocInt(1);
            handle = STBVorbis.stb_vorbis_open_memory(mem, error, null);
            if (handle == 0) {
                throw new IOException("Ogg illisible (" + error.get(0) + ") : " + file.getFileName());
            }
            STBVorbisInfo info = STBVorbisInfo.malloc(stack);
            STBVorbis.stb_vorbis_get_info(handle, info);
            int rate = info.sample_rate();
            int expected = Math.max(0, STBVorbis.stb_vorbis_stream_length_in_samples(handle));
            short[] out = new short[Math.max(2, expected * 2)];
            int written = 0;
            while (true) {
                chunk.clear();
                int frames = STBVorbis.stb_vorbis_get_samples_short_interleaved(handle, 2, chunk);
                if (frames <= 0) {
                    break;
                }
                if ((written + frames * 2) > out.length) {
                    out = java.util.Arrays.copyOf(out, Math.max(out.length * 2, written + frames * 2));
                }
                for (int i = 0; i < frames * 2; i++) {
                    out[written++] = chunk.get(i);
                }
            }
            return new PcmTrack(java.util.Arrays.copyOf(out, written), rate);
        } finally {
            if (handle != 0) {
                STBVorbis.stb_vorbis_close(handle);
            }
            MemoryUtil.memFree(chunk);
            MemoryUtil.memFree(mem);
        }
    }

    private OggDecoder() {}
}
