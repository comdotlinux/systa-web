package de.freaklamarsch.systarest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class STouchCanvasTest {

    static final int WHITE = 0xFFFFFF;
    static final int INK = 0x112233;
    static final int PAPER = 0xAABBCC;

    final STouchCanvas canvas = new STouchCanvas();

    /** One symbol set with a single 4x2 1-bit symbol, one font with 'A' (3 wide) and 'B' (2 wide), 8x2 cells. */
    static byte[] resources() {
        ByteBuffer b = ByteBuffer.allocate(28 + 12 + 28 + 12 + 8).order(ByteOrder.LITTLE_ENDIAN);
        // symbols: kind 1, no palette, 12 bytes, 4x2, 4 bytes per glyph, count 1
        b.putShort((short) 1).putShort((short) 0).putInt(12).putShort((short) 4).putShort((short) 2).putInt(4)
                .putInt(0).putInt(1).putInt(0);
        b.putShort((short) 0).putShort((short) 0x41).putShort((short) 4).putShort((short) 2);
        b.put((byte) 0b1001_0000).put((byte) 0b0110_0000).put((byte) 0).put((byte) 0);
        // font: kind 0, 8 byte character map, 12 bytes, 8x2, 2 bytes per glyph, count 2
        b.putShort((short) 0).putShort((short) 8).putInt(12).putShort((short) 8).putShort((short) 2).putInt(2)
                .putInt(0).putInt(2).putInt(0);
        b.putShort((short) 3).putShort((short) 2).put((byte) 0b1110_0000).put((byte) 0);
        b.putShort((short) 2).putShort((short) 2).put((byte) 0b1100_0000).put((byte) 0b1000_0000);
        b.put((byte) 1).put((byte) 'A').putShort((short) 0).put((byte) 'A').put((byte) 'B').putShort((short) 0);
        return b.array();
    }

    @Test
    void symbols_are_centered_on_their_position_and_use_foreground_for_set_bits() {
        assertThat(canvas.setResources(resources())).isTrue();

        assertThat(canvas.drawSymbol(10, 10, 0x0300, INK, PAPER)).isTrue(); // set 3 = first uploaded set

        // 4x2 centered on 10/10: columns 8..11, rows 9..10
        assertThat(row(8, 9, 4)).containsExactly(INK, PAPER, PAPER, INK);
        assertThat(row(8, 10, 4)).containsExactly(PAPER, INK, INK, PAPER);
        assertThat(canvas.getPixel(12, 9)).isEqualTo(WHITE);
    }

    @Test
    void right_anchored_text_ends_at_x_on_its_own_background() {
        canvas.setResources(resources());

        assertThat(canvas.drawText(20, 30, new byte[] { 'A', 'B' }, 3, 0x13, INK, PAPER)).isTrue();

        // 'A' 3 + 'B' 2 = 5 wide ending at 20: columns 16..20, bottom row 30
        assertThat(row(15, 29, 7)).containsExactly(WHITE, INK, INK, INK, INK, INK, WHITE);
        assertThat(row(15, 30, 7)).containsExactly(WHITE, PAPER, PAPER, PAPER, INK, PAPER, WHITE);
    }

    @Test
    void missing_fonts_and_symbols_draw_nothing() {
        canvas.setResources(resources());

        assertThat(canvas.drawText(20, 30, new byte[] { 'A' }, 1, 0, INK, PAPER)).isFalse(); // built-in font
        assertThat(canvas.drawSymbol(10, 10, 0x0400, INK, PAPER)).isFalse();
        assertThat(canvas.toPng()).isEqualTo(new STouchCanvas().toPng());
    }

    @Test
    void an_upload_in_chunks_becomes_active_on_activate_and_garbage_is_rejected() {
        byte[] data = resources();
        assertThat(canvas.uploaded()).isEqualTo(-1);
        canvas.eraseResources();
        canvas.flashResources(64, Arrays.copyOfRange(data, 64, data.length));
        assertThat(canvas.uploaded()).isEqualTo(data.length); // the furthest byte so far; the controller sends in order
        canvas.flashResources(0, Arrays.copyOf(data, 64));
        assertThat(canvas.hasResources()).isFalse();

        assertThat(canvas.activateResources()).isTrue();
        assertThat(canvas.getResources()).isEqualTo(data);
        assertThat(canvas.hasResources()).isTrue();
        assertThat(canvas.uploaded()).isEqualTo(-1);
        assertThat(canvas.setResources(new byte[] { 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9,
                9, 9, 9, 9, 9, 9 })).isFalse();
        assertThat(canvas.getResources()).isEqualTo(data);
        assertThat(canvas.flashResources(-1, new byte[1])).isFalse();
    }

    @Test
    void png_holds_the_pixels() throws Exception {
        canvas.fillRect(5, 6, 3, 4, INK); // corners in any order

        var image = ImageIO.read(new ByteArrayInputStream(canvas.toPng()));

        assertThat(image.getWidth()).isEqualTo(320);
        assertThat(image.getHeight()).isEqualTo(240);
        assertThat(image.getRGB(3, 4) & 0xFFFFFF).isEqualTo(INK);
        assertThat(image.getRGB(5, 6) & 0xFFFFFF).isEqualTo(INK);
        assertThat(image.getRGB(6, 6) & 0xFFFFFF).isEqualTo(WHITE);
    }

    private int[] row(int x, int y, int n) {
        int[] colors = new int[n];
        for (int i = 0; i < n; i++) {
            colors[i] = canvas.getPixel(x + i, y);
        }
        return colors;
    }
}
