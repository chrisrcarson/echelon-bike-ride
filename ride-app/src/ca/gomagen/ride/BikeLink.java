package ca.gomagen.ride;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.UUID;

/** Bluetooth connection to the bike. All state is touched on the main thread only. */
final class BikeLink {
    enum State { OFF, SEARCHING, CONNECTING, READY, NOT_FOUND, BLUETOOTH_OFF, VERIFICATION }

    interface Listener {
        void onState(State s);
        void onFrame(byte[] f);
    }

    private static final String TAG = "BikeRide";
    private static final UUID SERVICE_WRITE = UUID.fromString("0bf669f2-45f2-11e7-9598-0800200c9a66");
    private static final UUID[] NOTIFY = {
        UUID.fromString("0bf669f3-45f2-11e7-9598-0800200c9a66"),
        UUID.fromString("0bf669f4-45f2-11e7-9598-0800200c9a66")};
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private boolean wanted, busy;
    private State state = State.OFF;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private int counter = 1;

    BikeLink(Context c, Listener l) {
        context = c.getApplicationContext();
        listener = l;
    }

    State state() { return state; }

    void open() {
        if (wanted) return;
        wanted = true;
        search();
    }

    void close() {
        wanted = false;
        drop();
        set(State.OFF);
    }

    void send(final byte[] f) {
        if (write == null) return;
        enqueue(() -> {
            write.setValue(f);
            return gatt.writeCharacteristic(write);
        });
    }

    private void set(State s) {
        if (state == s) return;
        state = s;
        Log.i(TAG, "state " + s);
        listener.onState(s);
    }

    // --- Finding the bike ---

    private final Runnable search = this::search;

    private void search() {
        if (!wanted) return;
        drop();
        BluetoothManager m = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        BluetoothLeScanner s = a == null || !a.isEnabled() ? null : a.getBluetoothLeScanner();
        if (s == null) {
            set(State.BLUETOOTH_OFF);
            main.postDelayed(search, 5000);
            return;
        }
        if (state != State.NOT_FOUND) set(State.SEARCHING);
        scanner = s;
        s.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
        main.postDelayed(scanTimeout, 15000);
    }

    private final Runnable scanTimeout = () -> {
        stopScan();
        set(State.NOT_FOUND);
        main.postDelayed(search, 3000);
    };

    private void stopScan() {
        main.removeCallbacks(scanTimeout);
        if (scanner == null) return;
        try { scanner.stopScan(scan); } catch (IllegalStateException e) { Log.w(TAG, "stopScan", e); }
        scanner = null;
    }

    private final ScanCallback scan = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            String name = r.getScanRecord() == null ? null : r.getScanRecord().getDeviceName();
            if (name == null) name = r.getDevice().getName();
            if (name == null || !name.toUpperCase().startsWith("ECH")) return;
            final BluetoothDevice d = r.getDevice();
            main.post(() -> connect(d));
        }

        @Override public void onScanFailed(int code) { Log.w(TAG, "scan failed " + code); }
    };

    private void connect(BluetoothDevice d) {
        if (!wanted || scanner == null) return;
        stopScan();
        set(State.CONNECTING);
        gatt = d.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
        main.postDelayed(connectTimeout, 15000);
    }

    private final Runnable connectTimeout = () -> retry("connect timeout");

    private void retry(String why) {
        Log.w(TAG, "retry: " + why);
        drop();
        if (!wanted) return;
        set(State.SEARCHING);
        main.postDelayed(search, 2000);
    }

    /** Releases the connection and cancels everything pending. */
    private void drop() {
        main.removeCallbacks(search);
        main.removeCallbacks(connectTimeout);
        main.removeCallbacks(poll);
        main.removeCallbacks(opTimeout);
        main.removeCallbacks(writeGap);
        stopScan();
        queue.clear();
        busy = false;
        write = null;
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
    }

    // --- One Bluetooth operation at a time: Android rejects overlapping ones ---

    private interface Op { boolean run(); }

    private void enqueue(final Op op) {
        queue.add(() -> {
            if (gatt == null) return;
            busy = true;
            main.postDelayed(opTimeout, 3000);
            if (!op.run()) {
                Log.w(TAG, "operation rejected");
                done();
            }
        });
        if (!busy) next();
    }

    private void next() {
        Runnable r = queue.poll();
        if (r != null) r.run();
    }

    private void done() {
        main.removeCallbacks(opTimeout);
        main.removeCallbacks(writeGap);
        busy = false;
        next();
    }

    private final Runnable opTimeout = this::done;
    private final Runnable writeGap = this::done;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            send(Protocol.frame(Protocol.POLL, counter));
            counter = counter % 255 + 1;
            main.postDelayed(this, 2000);
        }
    };

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        private void on(BluetoothGatt g, Runnable r) {
            main.post(() -> { if (g == gatt) r.run(); });
        }

        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int s) {
            on(g, () -> {
                if (s == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) g.discoverServices();
                else retry("disconnected, status " + status);
            });
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            on(g, () -> ready(g));
        }

        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            on(g, BikeLink.this::done);
        }

        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            // The bike drops frames sent back to back, so leave a gap before the next one.
            on(g, () -> main.postDelayed(writeGap, 300));
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            final byte[] f = c.getValue().clone();
            on(g, () -> received(f));
        }
    };

    private void ready(BluetoothGatt g) {
        BluetoothGattService service = null;
        for (BluetoothGattService s : g.getServices()) if (s.getCharacteristic(SERVICE_WRITE) != null) service = s;
        if (service == null) {
            retry("bike service missing");
            return;
        }
        main.removeCallbacks(connectTimeout);
        write = service.getCharacteristic(SERVICE_WRITE);
        for (UUID id : NOTIFY) {
            final BluetoothGattCharacteristic c = service.getCharacteristic(id);
            final BluetoothGattDescriptor d = c == null ? null : c.getDescriptor(CCCD);
            if (d == null) continue;
            enqueue(() -> {
                g.setCharacteristicNotification(c, true);
                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                return g.writeDescriptor(d);
            });
        }
        send(Protocol.frame(Protocol.INFO));
        send(Protocol.frame(Protocol.RANGE));
        send(Protocol.frame(Protocol.INFO));
        set(State.READY);
        main.postDelayed(poll, 2000);
    }

    private void received(byte[] f) {
        if (!Protocol.valid(f)) return;
        int op = Protocol.u(f, 1);
        if (op != Protocol.POLL) {
            StringBuilder b = new StringBuilder();
            for (byte x : f) b.append(String.format("%02x ", x));
            Log.i(TAG, "RCV " + b);
        }
        if (op == Protocol.VERIFY) {
            // Never answered automatically: stop and tell the rider.
            wanted = false;
            drop();
            set(State.VERIFICATION);
            return;
        }
        listener.onFrame(f);
    }
}
