// SPDX-License-Identifier: GPL-3.0-or-later
package de.freaklamarsch.systarest;

import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.DeviceTouchSearch.DeviceTouchDeviceInfo;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

/** A tap reaches the controller like a finger: down for a few replies, then up. No real controller involved. */
class FakeSTouchPressTest {

    /** The touch state in the reply to an empty packet from the controller: button, x, y. */
    static int[] reply(FakeSTouch stouch, int pktId) {
        byte[] packet = {1, 0, 0, (byte) pktId, (byte) (pktId >> 8)};
        DatagramPacket reply = stouch.processCommands(new DatagramPacket(packet, packet.length));
        ByteBuffer b = ByteBuffer.wrap(reply.getData(), 0, reply.getLength()).order(ByteOrder.LITTLE_ENDIAN);
        return new int[] {b.get(7), b.getShort(8), b.getShort(10)};
    }

    @Test
    void a_tap_is_held_for_3_replies_and_then_released() {
        var stouch = new FakeSTouch();
        stouch.getDisplay().addButton(11, 0, 0, 100, 100);

        assertThat(reply(stouch, 1)).containsExactly(-1, -1, -1); // no finger yet
        stouch.touch(50, 40);
        for (int i = 0; i < FakeSTouch.PRESS_REPLIES; i++) {
            assertThat(reply(stouch, 2 + i)).containsExactly(11, 50, 40);
        }
        assertThat(reply(stouch, 5)).containsExactly(-1, -1, -1);
        assertThat(reply(stouch, 6)).containsExactly(-1, -1, -1);

        stouch.touch(60, 30); // the next tap is held again from its first reply
        assertThat(reply(stouch, 7)).containsExactly(11, 60, 30);
    }

    @Test
    void connecting_lifts_a_finger_left_down() throws Exception {
        try (var controller = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            var info = new DeviceTouchDeviceInfo();
            info.ip = "127.0.0.1";
            info.port = controller.getLocalPort();
            info.password = "1234";
            var stouch = new FakeSTouch();
            stouch.setInfo(info);
            stouch.getDisplay().addButton(11, 0, 0, 100, 100);
            stouch.touch(50, 40);
            Thread busy = Thread.ofVirtual().start(() -> {
                try {
                    var request = new DatagramPacket(new byte[64], 64);
                    controller.receive(request);
                    byte[] inUse = {8, 0, 0, 0, 0, 1, -2};
                    controller.send(new DatagramPacket(inUse, inUse.length, request.getSocketAddress()));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });

            assertThat(stouch.connect()).isEqualTo(FakeSTouch.ConnectionStatus.DEVICE_ALREADY_IN_USE);
            busy.join();
            assertThat(stouch.getDisplay().getButton()).isEqualTo(-1);
            assertThat(stouch.getDisplay().getX()).isEqualTo(-1);
        }
    }
}
