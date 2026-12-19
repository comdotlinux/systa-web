// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The controller's SystaService interface on UDP 7260 (SystaComfort II, V2.16.1; protocol from
 * github.com/mpetereit/Paradigma_SystaComfort_II). A request is the UDP password, a newline, then
 * {@code [Len] [Cmd ...] [CS]}; a reply is a 4-byte millisecond counter, then {@code [Type] [Len] [Data ...] [CS]}.
 * Each checksum makes the bytes from the newline (request) or the type (reply) to the end sum to 0 mod 256. After the
 * start the controller sends a round of monitoring blocks (type {@code fc}) every ~10 s for ~60 s.
 */
final class ServiceFrames {

    /**
     * The only commands the app ever sends on 7260: SystaService's monitoring start without {@code 16}, the bus monitor,
     * which makes the S-Touch screen redraw so the menu tour's screens never settle (seen twice on 2026-12-09). Write
     * commands are undocumented: an unknown code may change a setting.
     */
    private static final List<byte[]> START = List.of(new byte[] { 0x17 }, new byte[] { 0x1c, 0x0c, 0x18 },
            new byte[] { 0x14 });

    /** What a monitoring block sends for a sensor that isn't there: -30.0 (0xfed4). */
    private static final short NO_SENSOR = -300;

    private ServiceFrames() {
    }

    /** The start request frames, in the order they are sent. They hold the password: never log them. */
    static List<byte[]> startFrames(String password) {
        // DeviceTouchSearch decodes the password reply as ISO-8859-1: encode it back to the bytes the controller sent
        byte[] pass = password.getBytes(StandardCharsets.ISO_8859_1);
        return START.stream().map(cmd -> {
            byte[] frame = new byte[pass.length + cmd.length + 3];
            System.arraycopy(pass, 0, frame, 0, pass.length);
            frame[pass.length] = '\n';
            frame[pass.length + 1] = (byte) cmd.length;
            System.arraycopy(cmd, 0, frame, pass.length + 2, cmd.length);
            int sum = '\n' + cmd.length;
            for (byte b : cmd) {
                sum += b & 0xff;
            }
            frame[frame.length - 1] = (byte) -sum;
            return frame;
        }).toList();
    }

    /** Whether the reply's length and checksum fit: the bytes from its type to its checksum sum to 0 mod 256. */
    static boolean valid(byte[] reply, int length) {
        if (length < 7 || length < 7 + (reply[5] & 0xff)) {
            return false;
        }
        int sum = 0;
        for (int i = 4; i < 7 + (reply[5] & 0xff); i++) {
            sum += reply[i];
        }
        return (sum & 0xff) == 0;
    }

    /** Whether the reply is a valid monitoring block (type {@code fc}). */
    static boolean monitoring(byte[] reply, int length) {
        return valid(reply, length) && (reply[4] & 0xff) == 0xfc;
    }

    /**
     * The values in a reply, keyed like {@link HeatingValues}. Empty for an invalid frame, an echo, an answer, and the
     * blocks not decoded yet. Only the fields verified against the menu tour are read: on 2026-12-09, and on 2026-12-11
     * the drinking water S2 temperature and the tank target in block {@code 14 01}, matched offline against 12 complete
     * menu readings, then the hot water target, the boiler status and solar today against 15 readings and the Pi's
     * capture of the stream (2026-12-09 to 2026-12-11). The boiler fault in block {@code 0c 02} (offset 22, 0xffff
     * for none, as mpetereit documents it) was 0xffff in 197 of 197 frames from 2026-12-12 to 2026-12-19 while the
     * menus showed no boiler fault. The offsets count from the data after {@code [dev] [blk]}.
     */
    static Map<String, Double> parse(byte[] reply, int length) {
        var values = new LinkedHashMap<String, Double>();
        if (!monitoring(reply, length)) {
            return values;
        }
        int len = reply[5] & 0xff;
        if (len < 2) {
            return values; // no [dev] [blk]
        }
        ByteBuffer data = ByteBuffer.wrap(reply, 8, len - 2).slice();
        switch (String.format("%02x%02x/%02x", reply[6], reply[7], len)) {
            case "0c01/29" -> {
                tenths(values, data, 4, "temperature.outside");
                // the dashboard's "buffer top" is the hot water sensor TWO (compared with the tour on 2026-12-09)
                tenths(values, data, 6, "temperature.hot_water", "temperature.buffer_top");
                tenths(values, data, 8, "temperature.boiler_flow");
                tenths(values, data, 10, "temperature.boiler_return");
                tenths(values, data, 12, "temperature.room", "temperature.room_circuit");
                tenths(values, data, 24, "temperature.buffer_middle"); // TPO
                tenths(values, data, 26, "temperature.buffer_bottom"); // TPU
            }
            case "0c02/29" -> {
                tenths(values, data, 0, "temperature.room_target");
                // the set point of the hot water program's current phase; the menus' "Hot water target" was 2.0 above
                // it in 12 of 12 readings (55.0 and 52.0), and it switches at the program's times. 0 while the program
                // locks hot water: the menus show no target then, so NaN (no value) instead of a number
                short hotWater = data.getShort(8);
                values.put("temperature.hot_water_target", hotWater == 0 ? Double.NaN : hotWater / 10.0 + 2.0);
                tenths(values, data, 10, "temperature.buffer_target");
                // bit 1: the boiler is on, as the menus' status in 15 of 15 readings; set at each of the 52 times the
                // start counter went up, which follows the bit by 20 to 40 s
                values.put("boiler.on", (data.get(12) & 0x02) != 0 ? 1.0 : 0.0);
                values.put("boiler.operating.hours", (double) Integer.toUnsignedLong(data.getInt(14)));
                values.put("boiler.starts", (double) Integer.toUnsignedLong(data.getInt(18)));
                // the boiler's fault code, 0xffff without one
                values.put("fault.boiler", Short.toUnsignedInt(data.getShort(22)) == 0xffff ? 0.0 : 1.0);
            }
            case "2401/3e" -> { // the solar block is little endian
                data.order(ByteOrder.LITTLE_ENDIAN);
                tenths(values, data, 0, "temperature.collector");
                values.put("energy.solar_total", (double) Short.toUnsignedInt(data.getShort(33))); // whole kWh
            }
            case "1401/37" -> {
                tenths(values, data, 8, "temperature.drinking_water"); // S2
                tenths(values, data, 22, "temperature.tank_target");
                tenths(values, data, 44, "flow.drinking_water_max");
            }
            // every ~80 s; whole kWh, back to 0 at the controller's midnight, up in step with the total
            case "0b01/1f" -> values.put("energy.solar_today", (double) Short.toUnsignedInt(data.getShort(22)));
            default -> {
                // not decoded
            }
        }
        return values;
    }

    /** A signed 16-bit value in tenths at {@code at}, under each key; nothing for a missing sensor. */
    private static void tenths(Map<String, Double> values, ByteBuffer data, int at, String... keys) {
        short raw = data.getShort(at);
        if (raw != NO_SENSOR) {
            for (String key : keys) {
                values.put(key, raw / 10.0);
            }
        }
    }
}
