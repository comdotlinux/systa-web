// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The service interface's frames, with whole UDP payloads captured from the controller on 2026-12-09 08:59. */
class ServiceFramesTest {

    static final String ECHO_17 = "fd ce 11 14 0a 01 17 de";
    static final String BLOCK_0C01 = "fd de 3e 72 fc 29 0c 01 09 12 54 08 00 0b 02 45 01 d6 01 c8 00 b0 00 00 01 af fe "
            + "d4 01 84 fe d4 01 c8 01 bc fe d4 00 00 0b 26 6f 02 16 17 00 b5";
    static final String BLOCK_0C02 = "fd de 44 bc fc 29 0c 02 00 96 00 00 01 c7 00 00 02 08 01 f9 10 01 00 00 3e 73 00 "
            + "00 53 e8 ff ff 00 01 03 07 01 64 00 00 00 00 00 25 ac 00 00 2f";
    static final String BLOCK_2401 = "fd de 4d 06 fc 3e 24 01 3b 00 40 02 78 00 05 00 00 00 66 01 00 00 00 00 00 01 00 "
            + "01 11 00 08 36 09 0c 1a 00 00 00 00 00 00 67 6f 00 00 00 00 00 00 00 00 00 00 00 3c 00 3b 00 06 00 00 00 00 "
            + "00 00 00 00 00 6d";
    static final String BLOCK_1401 = "fd de 50 41 fc 37 14 01 02 17 26 6f 00 67 01 c6 01 9b 00 00 01 da 00 00 02 08 00 "
            + "00 00 00 02 33 00 fa 00 41 00 00 32 01 00 00 00 00 00 00 00 3b 01 2c 01 72 00 9f 0a 0a 00 00 00 00 00 2a";
    static final String BLOCK_0B01 = "fd de 9b 19 fc 1f 0b 01 00 3a 01 65 02 40 00 00 00 00 01 00 01 11 08 36 09 0c 00 "
            + "00 00 00 00 00 00 00 6f 67 1a a1";

    static byte[] bytes(String hex) {
        return HexFormat.ofDelimiter(" ").parseHex(hex);
    }

    static Map<String, Double> parse(String hex) {
        byte[] reply = bytes(hex);
        return ServiceFrames.parse(reply, reply.length);
    }

    @Test
    void the_app_sends_only_the_three_start_frames_each_with_the_password_and_its_checksum() {
        var frames = ServiceFrames.startFrames("Ab1õ");

        assertThat(frames).extracting(HexFormat.of()::formatHex).containsExactly(
                "416231f5" + "0a" + "01" + "17" + "de",
                "416231f5" + "0a" + "03" + "1c0c18" + "b3",
                "416231f5" + "0a" + "01" + "14" + "e1");
    }

    @Test
    void every_captured_reply_passes_the_checksum_and_a_changed_byte_fails_it() {
        for (String hex : new String[] { ECHO_17, BLOCK_0C01, BLOCK_0C02, BLOCK_2401, BLOCK_1401, BLOCK_0B01 }) {
            byte[] reply = bytes(hex);
            assertThat(ServiceFrames.valid(reply, reply.length)).as(hex).isTrue();
            reply[6]++;
            assertThat(ServiceFrames.valid(reply, reply.length)).as(hex).isFalse();
            assertThat(ServiceFrames.parse(reply, reply.length)).isEmpty();
        }
        byte[] cut = bytes(BLOCK_0C01);
        assertThat(ServiceFrames.valid(cut, cut.length - 1)).isFalse();
    }

    @Test
    void block_0c01_holds_the_temperatures_and_the_hot_water_sensor_is_the_buffer_top() {
        assertThat(parse(BLOCK_0C01)).containsOnly(entry("temperature.outside", 1.1),
                entry("temperature.hot_water", 58.1), entry("temperature.buffer_top", 58.1),
                entry("temperature.boiler_flow", 47.0), entry("temperature.boiler_return", 45.6),
                entry("temperature.room", 17.6), entry("temperature.room_circuit", 17.6),
                entry("temperature.buffer_middle", 45.6), entry("temperature.buffer_bottom", 44.4));
    }

    @Test
    void block_0c02_holds_the_targets_and_the_boiler_counters() {
        assertThat(parse(BLOCK_0C02)).containsOnly(entry("temperature.room_target", 15.0),
                entry("temperature.buffer_target", 50.5), entry("boiler.operating.hours", 15987.0),
                entry("boiler.starts", 21480.0), entry("temperature.hot_water_target", 54.0), entry("boiler.on", 0.0),
                entry("fault.boiler", 0.0));
    }

    @Test
    void the_boiler_fault_at_22_is_none_for_ffff_and_a_fault_for_any_other_code() {
        byte[] fault = patched(bytes(BLOCK_0C02), 22, 0x00, 0x0c); // ff ff in the recorded block
        assertThat(ServiceFrames.valid(fault, fault.length)).isTrue();
        assertThat(ServiceFrames.parse(fault, fault.length)).contains(entry("fault.boiler", 1.0));
    }

    /** {@code reply} with the data bytes from {@code at} on replaced and the checksum corrected. */
    static byte[] patched(byte[] reply, int at, int... data) {
        for (int i = 0; i < data.length; i++) {
            reply[reply.length - 1] += (byte) (reply[8 + at + i] - data[i]);
            reply[8 + at + i] = (byte) data[i];
        }
        return reply;
    }

    @Test
    void the_hot_water_target_is_2_degrees_above_the_set_point_and_missing_while_locked_and_bit_1_is_the_boiler() {
        // the set point at 8 (02 08 = 52.0 in the recorded block), the status byte at 12 (10 = off)
        byte[] on = patched(patched(bytes(BLOCK_0C02), 8, 0x02, 0x26), 12, 0x12);
        assertThat(ServiceFrames.valid(on, on.length)).isTrue();
        assertThat(ServiceFrames.parse(on, on.length)).contains(entry("temperature.hot_water_target", 57.0),
                entry("boiler.on", 1.0), entry("temperature.buffer_target", 50.5));

        byte[] locked = patched(bytes(BLOCK_0C02), 8, 0, 0);
        assertThat(ServiceFrames.parse(locked, locked.length).get("temperature.hot_water_target")).isNaN();
    }

    @Test
    void block_0b01_gives_solar_today_in_whole_kwh() {
        assertThat(parse(BLOCK_0B01)).containsOnly(entry("energy.solar_today", 0.0));
        byte[] sunny = patched(bytes(BLOCK_0B01), 22, 0x00, 0x0d);
        assertThat(ServiceFrames.parse(sunny, sunny.length)).containsOnly(entry("energy.solar_today", 13.0));
    }

    @Test
    void the_solar_block_is_little_endian() {
        assertThat(parse(BLOCK_2401)).containsOnly(entry("temperature.collector", 5.9),
                entry("energy.solar_total", 28519.0));
    }

    @Test
    void block_1401_gives_the_drinking_water_s2_the_tank_target_and_the_maximum_flow_and_echoes_give_nothing() {
        // data offset 8 is 01 9b, 22 is 02 33, 44 is 00 9f
        assertThat(parse(BLOCK_1401)).containsOnly(entry("temperature.drinking_water", 41.1),
                entry("temperature.tank_target", 56.3), entry("flow.drinking_water_max", 15.9));
        assertThat(parse(ECHO_17)).isEmpty();
        byte[] echo = bytes(ECHO_17);
        assertThat(ServiceFrames.monitoring(echo, echo.length)).isFalse();
    }

    @Test
    void a_monitoring_frame_too_short_for_a_block_gives_nothing() {
        byte[] reply = bytes("00 00 00 00 fc 01 0c f7"); // fc + 01 + 0c + f7 = 0 mod 256
        assertThat(ServiceFrames.monitoring(reply, reply.length)).isTrue();
        assertThat(ServiceFrames.parse(reply, reply.length)).isEmpty();
        byte[] empty = bytes("00 00 00 00 fc 00 04");
        assertThat(ServiceFrames.parse(empty, empty.length)).isEmpty();
    }

    @Test
    void a_missing_sensor_is_left_out() {
        byte[] reply = bytes(BLOCK_0C01);
        // outside (data offset 4 after [dev] [blk]) reads 0xfed4 = -30.0, the checksum adjusted
        int at = 8 + 4;
        int delta = (0xfe - (reply[at] & 0xff)) + (0xd4 - (reply[at + 1] & 0xff));
        reply[at] = (byte) 0xfe;
        reply[at + 1] = (byte) 0xd4;
        reply[reply.length - 1] = (byte) (reply[reply.length - 1] - delta);

        assertThat(ServiceFrames.parse(reply, reply.length)).doesNotContainKey("temperature.outside")
                .containsEntry("temperature.hot_water", 58.1);
    }
}
