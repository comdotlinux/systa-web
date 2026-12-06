// SPDX-License-Identifier: GPL-3.0-or-later
// Written for systa-web, not part of upstream SystaPi.
package de.freaklamarsch.systarest;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/**
 * The S-Touch screen as 320x240 RGB pixels, drawn like the S-Touch app draws it: with the fonts and symbols the
 * controller uploads via SYSTEM_ERASERESOURCE / SYSTEM_FLASHRESOURCE / SYSTEM_ACTIVATERESOURCE.
 * <p>
 * Resource format (reverse engineered from a SystaComfort II, firmware V2.16.1): a sequence of sections, each a
 * 28 byte little endian header {@code u16 kind (1 = symbols, 0 = font), u16 extraLength, u32 size, u16 width,
 * u16 height, u32 bytesPerGlyph, u32 address, u32 count, u32 extraAddress}, then {@code size} bytes of glyphs, then
 * {@code extraLength} bytes (a palette for symbols, a character map for fonts). Symbol glyphs are
 * {@code u16 0, u16 format, u16 width, u16 height} + rows; the low nibble of format is the bits per pixel. Font glyphs
 * are {@code u16 advance, u16 height} + 1 bit rows. Rows are MSB first and byte aligned.
 * <p>
 * Ids below {@link #FIRST_ID} are built into the S-Touch app and not uploaded; they are not drawn.
 */
public class STouchCanvas {

	public static final int WIDTH = 320;
	public static final int HEIGHT = 240;
	/** Font and symbol ids 0-2 are the app's built-in ones, the uploaded ones start at 3. */
	static final int FIRST_ID = 3;
	private static final int MAX_RESOURCE_SIZE = 4 * 1024 * 1024;

	private record Bitmap(int width, int height, int bpp, int[] palette, int offset) {
	}

	private record Font(int height, int rowBytes, int[] glyphOffset, int[] advance) {
	}

	private final int[] pixels = new int[WIDTH * HEIGHT];
	private byte[] upload = new byte[0];
	private int uploadLength;
	private boolean uploading;
	private byte[] resources = new byte[0];
	private List<List<Bitmap>> symbols = List.of();
	private List<Font> fonts = List.of();

	public STouchCanvas() {
		Arrays.fill(pixels, 0xFFFFFF);
	}

	/** SYSTEM_ERASERESOURCE: the controller starts a new upload. */
	public synchronized void eraseResources() {
		upload = new byte[0];
		uploadLength = 0;
		uploading = true;
	}

	/** Bytes received so far of an upload in progress, -1 while none runs. */
	public synchronized int uploaded() {
		return uploading ? uploadLength : -1;
	}

	/** Whether fonts and symbols are active: without them the canvas cannot draw texts and symbols. */
	public synchronized boolean hasResources() {
		return resources.length > 0;
	}

	/** SYSTEM_FLASHRESOURCE: one chunk of the upload. */
	public synchronized boolean flashResources(int offset, byte[] data) {
		long end = (long) offset + data.length;
		if (offset < 0 || end > MAX_RESOURCE_SIZE) {
			return false;
		}
		if (end > upload.length) {
			upload = Arrays.copyOf(upload, (int) Math.max(end, Math.min(MAX_RESOURCE_SIZE, upload.length * 2L)));
		}
		System.arraycopy(data, 0, upload, offset, data.length);
		uploadLength = Math.max(uploadLength, (int) end);
		return true;
	}

	/** SYSTEM_ACTIVATERESOURCE: the upload is complete. */
	public synchronized boolean activateResources() {
		uploading = false;
		return setResources(Arrays.copyOf(upload, uploadLength));
	}

	/** The active resources, to hand to {@link #setResources(byte[])} of a later session. */
	public synchronized byte[] getResources() {
		return resources.clone();
	}

	/** @return {@code false} if {@code data} is not a resource set this class understands; nothing changes then */
	public synchronized boolean setResources(byte[] data) {
		List<List<Bitmap>> newSymbols = new ArrayList<>();
		List<Font> newFonts = new ArrayList<>();
		ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
		try {
			int p = 0;
			while (p + 28 <= data.length) {
				int kind = u16(b, p);
				int extraLength = u16(b, p + 2);
				int size = b.getInt(p + 4);
				int width = u16(b, p + 8);
				int height = u16(b, p + 10);
				int bytesPerGlyph = b.getInt(p + 12);
				int count = b.getInt(p + 20);
				int glyphs = p + 28;
				int extra = glyphs + size;
				if (size < 0 || count < 0 || extra + extraLength > data.length) {
					return false;
				}
				if (kind == 1) {
					int[] palette = extraLength == 0 ? null : palette(b, extra);
					List<Bitmap> set = new ArrayList<>();
					for (int g = 0; g < count; g++) {
						int r = glyphs + g * (8 + bytesPerGlyph);
						set.add(new Bitmap(width, height, u16(b, r + 2) & 0xF, palette, r + 8));
					}
					newSymbols.add(set);
				} else if (kind == 0) {
					newFonts.add(font(b, glyphs, extra, width, height, bytesPerGlyph, count));
				} else {
					return false;
				}
				p = extra + extraLength;
			}
		} catch (IndexOutOfBoundsException e) {
			return false;
		}
		resources = data.clone();
		symbols = newSymbols;
		fonts = newFonts;
		return true;
	}

	private static int u16(ByteBuffer b, int p) {
		return b.getShort(p) & 0xFFFF;
	}

	/** {@code u16 bitsPerPixel} followed by 2^bpp RGB565 colors. */
	private static int[] palette(ByteBuffer b, int p) {
		int[] colors = new int[1 << u16(b, p)];
		for (int i = 0; i < colors.length; i++) {
			colors[i] = rgb(u16(b, p + 2 + 2 * i));
		}
		return colors;
	}

	/** Character map: {@code u8 rangeCount, u8 defaultChar, u16 0}, then per range {@code u8 first, u8 last, u16 firstGlyph}. */
	private static Font font(ByteBuffer b, int glyphs, int map, int width, int height, int bytesPerGlyph, int count) {
		int[] glyphOffset = new int[256];
		int[] advance = new int[256];
		Arrays.fill(glyphOffset, -1);
		int ranges = b.get(map) & 0xFF;
		for (int i = 0; i < ranges; i++) {
			int e = map + 4 + 4 * i;
			int first = b.get(e) & 0xFF;
			int last = b.get(e + 1) & 0xFF;
			int glyph = u16(b, e + 2);
			for (int c = first; c <= last && glyph + c - first < count; c++) {
				int r = glyphs + (glyph + c - first) * (4 + bytesPerGlyph);
				glyphOffset[c] = r + 4;
				advance[c] = u16(b, r);
			}
		}
		int fallback = b.get(map + 1) & 0xFF;
		for (int c = 0; c < 256; c++) {
			if (glyphOffset[c] < 0 && glyphOffset[fallback] >= 0) {
				glyphOffset[c] = glyphOffset[fallback];
				advance[c] = advance[fallback];
			}
		}
		return new Font(height, (width + 7) / 8, glyphOffset, advance);
	}

	/** RGB565 to 0xRRGGBB, the same way FakeSTouchDisplay converts colors. */
	static int rgb(int rgb565) {
		int r = (rgb565 >> 11) & 0x1F;
		int g = (rgb565 >> 5) & 0x3F;
		int b = rgb565 & 0x1F;
		return ((r << 3) | (r >> 2)) << 16 | ((g << 2) | (g >> 4)) << 8 | ((b << 3) | (b >> 2));
	}

	public synchronized void clear(int color) {
		Arrays.fill(pixels, color);
	}

	/** Fills the rectangle including both corners, given in any order. */
	public synchronized void fillRect(int x1, int y1, int x2, int y2, int color) {
		for (int y = Math.max(0, Math.min(y1, y2)); y <= Math.min(HEIGHT - 1, Math.max(y1, y2)); y++) {
			for (int x = Math.max(0, Math.min(x1, x2)); x <= Math.min(WIDTH - 1, Math.max(x1, x2)); x++) {
				pixels[y * WIDTH + x] = color;
			}
		}
	}

	/**
	 * Draws text on its own background. {@code y} is the bottom row. Style bits 0x30 anchor {@code x}: 0x00 the text
	 * starts there, 0x10 it ends there, 0x20 it is centered on it.
	 *
	 * @return {@code false} if the font was not uploaded
	 */
	public synchronized boolean drawText(int x, int y, byte[] text, int fontId, int style, int ink, int paper) {
		int index = fontId - FIRST_ID;
		if (index < 0 || index >= fonts.size()) {
			return false;
		}
		Font font = fonts.get(index);
		int width = 0;
		for (byte c : text) {
			width += font.advance[c & 0xFF];
		}
		int left = switch (style & 0x30) {
		case 0x10 -> x - width + 1;
		case 0x20 -> x - width / 2;
		default -> x;
		};
		int top = y - font.height + 1;
		for (byte c : text) {
			int offset = font.glyphOffset[c & 0xFF];
			int advance = font.advance[c & 0xFF];
			for (int row = 0; row < font.height; row++) {
				for (int col = 0; col < advance; col++) {
					boolean on = offset >= 0 && col < font.rowBytes * 8
							&& (resources[offset + row * font.rowBytes + col / 8] >> (7 - col % 8) & 1) != 0;
					set(left + col, top + row, on ? ink : paper);
				}
			}
			left += advance;
		}
		return true;
	}

	/**
	 * Draws a symbol centered on x/y. The id's high byte picks the uploaded symbol set, the low byte the symbol in
	 * it. Symbols without a palette blend from {@code background} (0) to {@code foreground} (all bits set).
	 *
	 * @return {@code false} if the symbol was not uploaded
	 */
	public synchronized boolean drawSymbol(int x, int y, int id, int foreground, int background) {
		Bitmap bitmap = symbol(id);
		if (bitmap == null) {
			return false;
		}
		int left = x - bitmap.width / 2;
		int top = y - bitmap.height / 2;
		int stride = (bitmap.width * bitmap.bpp + 7) / 8;
		int max = (1 << bitmap.bpp) - 1;
		for (int row = 0; row < bitmap.height; row++) {
			for (int col = 0; col < bitmap.width; col++) {
				int bit = col * bitmap.bpp;
				int v = resources[bitmap.offset + row * stride + bit / 8] >> (8 - bitmap.bpp - bit % 8) & max;
				set(left + col, top + row,
						bitmap.palette != null ? bitmap.palette[v] : blend(background, foreground, v, max));
			}
		}
		return true;
	}

	/** Paints the area a symbol centered on x/y covers in {@code color}. */
	public synchronized boolean deleteSymbol(int x, int y, int id, int color) {
		Bitmap bitmap = symbol(id);
		if (bitmap == null) {
			return false;
		}
		int left = x - bitmap.width / 2;
		int top = y - bitmap.height / 2;
		fillRect(left, top, left + bitmap.width - 1, top + bitmap.height - 1, color);
		return true;
	}

	private Bitmap symbol(int id) {
		int set = (id >> 8) - FIRST_ID;
		int glyph = id & 0xFF;
		if (set < 0 || set >= symbols.size() || glyph >= symbols.get(set).size()) {
			return null;
		}
		return symbols.get(set).get(glyph);
	}

	private static int blend(int from, int to, int v, int max) {
		int color = 0;
		for (int shift = 0; shift <= 16; shift += 8) {
			int a = from >> shift & 0xFF;
			int b = to >> shift & 0xFF;
			color |= (a + (b - a) * v / max) << shift;
		}
		return color;
	}

	private void set(int x, int y, int color) {
		if (x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT) {
			pixels[y * WIDTH + x] = color;
		}
	}

	/** @return the color at x/y as 0xRRGGBB */
	public synchronized int getPixel(int x, int y) {
		return pixels[y * WIDTH + x];
	}

	/** The screen as PNG, encoded without AWT so it also works in a GraalVM native image. */
	public synchronized byte[] toPng() {
		byte[] raw = new byte[HEIGHT * (1 + WIDTH * 3)];
		int i = 0;
		for (int y = 0; y < HEIGHT; y++) {
			raw[i++] = 0; // filter type: none
			for (int x = 0; x < WIDTH; x++) {
				int c = pixels[y * WIDTH + x];
				raw[i++] = (byte) (c >> 16);
				raw[i++] = (byte) (c >> 8);
				raw[i++] = (byte) c;
			}
		}
		ByteArrayOutputStream idat = new ByteArrayOutputStream();
		try (DeflaterOutputStream deflater = new DeflaterOutputStream(idat)) {
			deflater.write(raw);
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e); // cannot happen for an in-memory stream
		}
		ByteBuffer header = ByteBuffer.allocate(13).putInt(WIDTH).putInt(HEIGHT).put((byte) 8).put((byte) 2)
				.put((byte) 0).put((byte) 0).put((byte) 0);
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		png.writeBytes(new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' });
		chunk(png, "IHDR", header.array());
		chunk(png, "IDAT", idat.toByteArray());
		chunk(png, "IEND", new byte[0]);
		return png.toByteArray();
	}

	private static void chunk(ByteArrayOutputStream png, String type, byte[] data) {
		byte[] typeBytes = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
		CRC32 crc = new CRC32();
		crc.update(typeBytes);
		crc.update(data);
		png.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
		png.writeBytes(typeBytes);
		png.writeBytes(data);
		png.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
	}
}
