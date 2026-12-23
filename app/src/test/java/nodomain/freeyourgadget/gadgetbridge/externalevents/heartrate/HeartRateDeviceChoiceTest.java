/*  Copyright (C) 2026  Sean Chezzi

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Arrays;

/// All addresses are invented.
public class HeartRateDeviceChoiceTest {
    private static final String A = "00:11:22:33:44:55";
    private static final String B = "00:11:22:33:44:66";
    private static final String C = "00:11:22:33:44:77";

    private static HeartRateDeviceChoice.Candidate device(final String address, final boolean heartRate, final boolean allowed,
                                                          final boolean connected) {
        return new HeartRateDeviceChoice.Candidate(address, heartRate, allowed, connected);
    }

    private static HeartRateDeviceChoice.Choice choose(final boolean global, final String address,
                                                       final HeartRateDeviceChoice.Candidate... known) {
        return HeartRateDeviceChoice.choose(global, address, Arrays.asList(known));
    }

    private static void assertDevice(final HeartRateDeviceChoice.Candidate expected, final HeartRateDeviceChoice.Choice choice) {
        assertEquals(HeartRateDeviceChoice.Kind.DEVICE, choice.kind);
        assertSame(expected, choice.device);
    }

    private static void assertNoDevice(final HeartRateDeviceChoice.Kind kind, final HeartRateDeviceChoice.Choice choice) {
        assertEquals(kind, choice.kind);
        assertNull(choice.device);
    }

    // the global switch

    @Test
    public void withoutTheGlobalSwitchTheAnswerIsDisabledAndTellsNoDevice() {
        final HeartRateDeviceChoice.Candidate a = device(A, true, true, true);
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED, choose(false, null, a));
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED, choose(false, A, a));
        // a device that is not known doesn't matter either
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED, choose(false, B, a));
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED, choose(false, null));
    }

    // a query that names a device

    @Test
    public void aDeviceThatIsNamedAnswersWhateverItsSwitchSays() {
        final HeartRateDeviceChoice.Candidate off = device(A, true, false, false);
        // the plan then answers DISABLED for that device
        assertDevice(off, choose(true, A, off));
    }

    @Test
    public void theNamedDeviceIsFoundWhateverTheCaseOfTheAddress() {
        final HeartRateDeviceChoice.Candidate a = device("AA:BB:CC:DD:EE:01", true, true, true);
        assertDevice(a, choose(true, "aa:bb:cc:dd:ee:01", a));
    }

    @Test
    public void theNamedDeviceAnswersEvenIfAnotherOneIsConnectedAndAllowed() {
        final HeartRateDeviceChoice.Candidate a = device(A, true, true, false);
        final HeartRateDeviceChoice.Candidate b = device(B, true, true, true);
        assertDevice(a, choose(true, A, b, a));
    }

    @Test
    public void aNamedDeviceThatIsNotKnownGetsNoAnswer() {
        assertNoDevice(HeartRateDeviceChoice.Kind.IGNORE, choose(true, C, device(A, true, true, true)));
        assertNoDevice(HeartRateDeviceChoice.Kind.IGNORE, choose(true, C));
    }

    @Test
    public void aNamedDeviceWithoutAHeartRateGetsNoAnswer() {
        assertNoDevice(HeartRateDeviceChoice.Kind.IGNORE, choose(true, A, device(A, false, true, true)));
    }

    @Test
    public void anEmptyAddressNamesNoDevice() {
        final HeartRateDeviceChoice.Candidate a = device(A, true, true, true);
        assertDevice(a, choose(true, "", a));
    }

    // a query that names no device

    @Test
    public void withoutAnAddressTheFirstAllowedConnectedDeviceAnswers() {
        final HeartRateDeviceChoice.Candidate a = device(A, true, true, false);
        final HeartRateDeviceChoice.Candidate b = device(B, true, true, true);
        final HeartRateDeviceChoice.Candidate c = device(C, true, true, true);
        assertDevice(b, choose(true, null, a, b, c));
    }

    @Test
    public void withoutAnAddressTheFirstAllowedDeviceAnswersIfNoneIsConnected() {
        final HeartRateDeviceChoice.Candidate a = device(A, true, true, false);
        final HeartRateDeviceChoice.Candidate b = device(B, true, true, false);
        assertDevice(a, choose(true, null, a, b));
    }

    @Test
    public void withoutAnAddressADeviceThatIsNotAllowedNeverAnswers() {
        final HeartRateDeviceChoice.Candidate off = device(A, true, false, true);
        final HeartRateDeviceChoice.Candidate on = device(B, true, true, false);
        // the connected one may not be read, the one that may is not connected: it answers
        assertDevice(on, choose(true, null, off, on));
    }

    @Test
    public void withoutAnAddressADeviceWithoutAHeartRateNeverAnswers() {
        final HeartRateDeviceChoice.Candidate noHeartRate = device(A, false, true, true);
        final HeartRateDeviceChoice.Candidate ring = device(B, true, true, true);
        assertDevice(ring, choose(true, null, noHeartRate, ring));
    }

    @Test
    public void withoutAnAddressAndWithoutAnAllowedDeviceTheAnswerIsDisabledAndTellsNoDevice() {
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED,
                choose(true, null, device(A, true, false, true), device(B, false, true, true)));
        assertNoDevice(HeartRateDeviceChoice.Kind.DISABLED, choose(true, null));
    }
}
