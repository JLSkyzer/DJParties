package fr.killian.djparties.client.audio;

import fr.killian.djparties.dsp.PcmTrack;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Decode un fichier Ogg Vorbis en PCM 16 bits stereo avec STB Vorbis (deja livre avec Minecraft). */
public final class OggDecoder {
    public static PcmTrack decode(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer mem = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            mem.put(bytes).flip();
            IntBuffer channels = stack.mallocInt(1);
            IntBuffer rate = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(mem, channels, rate);
            if (pcm == null) {
                throw new IOException("Ogg illisible : " + file.getFileName());
            }
            try {
                int ch = channels.get(0);
                int frames = pcm.remaining() / ch;
                short[] out = new short[frames * 2];
                for (int i = 0; i < frames; i++) {
                    short l = pcm.get(i * ch);
                    out[2 * i] = l;
                    out[2 * i + 1] = ch > 1 ? pcm.get(i * ch + 1) : l;
                }
                return new PcmTrack(out, rate.get(0));
            } finally {
                MemoryUtil.memFree(pcm);
            }
        } finally {
            MemoryUtil.memFree(mem);
        }
    }

    private OggDecoder() {}
}
