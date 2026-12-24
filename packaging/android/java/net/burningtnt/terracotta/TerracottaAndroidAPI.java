package net.burningtnt.terracotta;

import android.content.Context;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/* loaded from: classes.dex */
public final class TerracottaAndroidAPI {
    private static final long FD_PENDING = 2147483648L;
    private static final long FD_REJECT = 2147483649L;
    private static volatile VpnServiceRequest pendingRequest;
    private static volatile RuntimeContext runtimeContext;

    /* loaded from: classes.dex */
    public enum RoomType {
        TERRACOTTA_LEGACY,
        PCL2CE,
        SCAFFOLDING
    }

    /* loaded from: classes.dex */
    public interface VpnServiceCallback {
        void onStartVpnService();
    }

    /* loaded from: classes.dex */
    public interface VpnServiceRequest {
        void reject();

        ParcelFileDescriptor startVpnService(VpnService.Builder builder);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static native void finishExportLogs0(long j);

    private static native String getMetadata0();

    private static native String getState0();

    private static native void panic0();

    private static native long prepareExportLogs0();

    private static native boolean setGuesting0(String str, String str2);

    private static native void setScanning0(String str, String str2);

    private static native void setWaiting0();

    private static native int start0(String str, int i);

    private static native int verifyRoomCode0(String str);

    /* loaded from: classes.dex */
    public static final class Metadata {
        private final String easyTierVersion;
        private final long terracottaCompileTime;
        private final String terracottaVersion;

        private Metadata(String str, long j, String str2) {
            this.terracottaVersion = str;
            this.terracottaCompileTime = j;
            this.easyTierVersion = str2;
        }

        public String getTerracottaVersion() {
            return this.terracottaVersion;
        }

        public long getTerracottaCompileTime() {
            return this.terracottaCompileTime;
        }

        public String getEasyTierVersion() {
            return this.easyTierVersion;
        }
    }

    static {
        System.setProperty("net.burningtnt.terracotta.native_location", TerracottaAndroidAPI.class.getName().replace('.', '/'));
        System.loadLibrary("terracotta");
        pendingRequest = null;
        runtimeContext = null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* loaded from: classes.dex */
    public static final class RuntimeContext {
        private final RandomAccessFile logging;
        private final VpnServiceCallback vpnServiceCallback;

        public RuntimeContext(VpnServiceCallback vpnServiceCallback, RandomAccessFile randomAccessFile) {
            this.vpnServiceCallback = vpnServiceCallback;
            this.logging = randomAccessFile;
        }
    }

    public static VpnServiceRequest getPendingVpnServiceRequest() {
        VpnServiceRequest vpnServiceRequest = pendingRequest;
        if (vpnServiceRequest != null) {
            return vpnServiceRequest;
        }
        throw new IllegalStateException("There's no pending VpnService request.");
    }

    /* JADX WARN: Type inference failed for: r2v7, types: [java.lang.String, int] */
    public static synchronized Metadata initialize(Context context, VpnServiceCallback vpnServiceCallback) {
        Metadata metadata;
        synchronized (TerracottaAndroidAPI.class) {
            Objects.requireNonNull(context, "context");
            Objects.requireNonNull(vpnServiceCallback, "callback");
            if (runtimeContext != null) {
                throw new IllegalStateException("Terracotta Android has already started.");
            }
            File file = new File(context.getFilesDir(), "net.burningtnt.terracotta");
            File file2 = new File(file, "rs");
            file2.mkdirs();
            if (!file2.isDirectory()) {
                throw new RuntimeException("Cannot create net.burningtnt.terracotta/rs directory.");
            }
            try {
                RandomAccessFile randomAccessFile = new RandomAccessFile(new File(file, "application.log"), "rw");
                int start0 = start0(file2.getAbsolutePath(), ParcelFileDescriptor.dup(randomAccessFile.getFD()).toString());
                if (start0 != 0) {
                    throw new RuntimeException("Cannot start Terracotta Android: " + start0);
                }
                runtimeContext = new RuntimeContext(vpnServiceCallback, randomAccessFile);
                String[] split = getMetadata0().split("\u0000", 4);
                if (split.length != 3) {
                    throw new AssertionError("Should NOT be here.");
                }
                metadata = new Metadata(split[0], Long.parseLong(split[1]), split[2]);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return metadata;
    }

    public static String getState() {
        assertStarted();
        return getState0();
    }

    public static void setWaiting() {
        assertStarted();
        setWaiting0();
    }

    public static void setScanning(String str, String str2) {
        assertStarted();
        setScanning0(str, str2);
    }

    public static boolean setGuesting(String str, String str2) {
        Objects.requireNonNull(str, "room");
        assertStarted();
        return setGuesting0(str, str2);
    }

    public static RoomType parseRoomCode(String str) {
        Objects.requireNonNull(str, "room");
        assertStarted();
        int verifyRoomCode0 = verifyRoomCode0(str);
        if (verifyRoomCode0 == -1) {
            return null;
        }
        if (verifyRoomCode0 == 1) {
            return RoomType.TERRACOTTA_LEGACY;
        }
        if (verifyRoomCode0 == 2) {
            return RoomType.PCL2CE;
        }
        if (verifyRoomCode0 == 3) {
            return RoomType.SCAFFOLDING;
        }
        throw new AssertionError("Should NOT be here.");
    }

    public static Reader collectLogs() throws IOException {
        assertStarted();
        final long prepareExportLogs0 = prepareExportLogs0();
        if (prepareExportLogs0 != 0) {
            final RandomAccessFile randomAccessFile = runtimeContext.logging;
            randomAccessFile.seek(0L);
            return new BufferedReader(new InputStreamReader(new InputStream() {                 private final AtomicBoolean closed = new AtomicBoolean(false);

                @Override // java.io.InputStream
                public int read() throws IOException {
                    assertOpen();
                    return randomAccessFile.read();
                }

                @Override // java.io.InputStream
                public int read(byte[] bArr) throws IOException {
                    assertOpen();
                    return randomAccessFile.read(bArr);
                }

                @Override // java.io.InputStream
                public int read(byte[] bArr, int i, int i2) throws IOException {
                    assertOpen();
                    return randomAccessFile.read(bArr, i, i2);
                }

                @Override // java.io.InputStream
                public int available() throws IOException {
                    assertOpen();
                    return Math.toIntExact(randomAccessFile.length() - randomAccessFile.getFilePointer());
                }

                @Override // java.io.InputStream, java.io.Closeable, java.lang.AutoCloseable
                public void close() throws IOException {
                    super.close();
                    cleanup();
                }

                protected void finalize() throws Throwable {
                    super.finalize();
                    cleanup();
                }

                private void assertOpen() throws IOException {
                    if (this.closed.get()) {
                        throw new IOException("Stream has already been closed");
                    }
                }

                private void cleanup() {
                    if (this.closed.compareAndSet(false, true)) {
                        TerracottaAndroidAPI.finishExportLogs0(prepareExportLogs0);
                    }
                }
            }, StandardCharsets.UTF_8));
        }
        throw new RuntimeException("Cannot export logs from Terracotta Android.");
    }

    @Deprecated
    public static void panic() {
        panic0();
        throw new AssertionError("Should NOT be here: A RuntimeException should be thrown in panic0");
    }

    private static int onVpnServiceStateChanged(byte b, byte b2, byte b3, byte b4, final short s, final String str) throws UnknownHostException {
        if (pendingRequest != null) {
            throw new AssertionError("Should NOT be here.");
        }
        final AtomicLong atomicLong = new AtomicLong(FD_PENDING);
        final InetAddress byAddress = InetAddress.getByAddress(new byte[]{b, b2, b3, b4});
        pendingRequest = new VpnServiceRequest() {             /*  JADX ERROR: JadxRuntimeException in pass: ConstructorVisitor
                jadx.core.utils.exceptions.JadxRuntimeException: Can't remove SSA var: r0v2 ??, still in use, count: 1, list:
                  (r0v2 ?? I:java.util.ArrayList) from 0x0010: INVOKE (r0v2 ?? I:java.util.ArrayList) VIRTUAL call: java.util.ArrayList.<init>():void A[MD:():void (c)] (LINE:399)
                	at jadx.core.utils.InsnRemover.removeSsaVar(InsnRemover.java:151)
                	at jadx.core.utils.InsnRemover.unbindResult(InsnRemover.java:116)
                	at jadx.core.utils.InsnRemover.unbindInsn(InsnRemover.java:80)
                	at jadx.core.utils.BlockUtils.replaceInsn(BlockUtils.java:1107)
                	at jadx.core.dex.visitors.ConstructorVisitor.processInvoke(ConstructorVisitor.java:97)
                	at jadx.core.dex.visitors.ConstructorVisitor.replaceInvoke(ConstructorVisitor.java:51)
                	at jadx.core.dex.visitors.ConstructorVisitor.visit(ConstructorVisitor.java:34)
                */
            @Override // net.burningtnt.terracotta.TerracottaAndroidAPI.VpnServiceRequest
            public android.os.ParcelFileDescriptor startVpnService(
            /*  JADX ERROR: JadxRuntimeException in pass: ConstructorVisitor
                jadx.core.utils.exceptions.JadxRuntimeException: Can't remove SSA var: r0v2 ??, still in use, count: 1, list:
                  (r0v2 ?? I:java.util.ArrayList) from 0x0010: INVOKE (r0v2 ?? I:java.util.ArrayList) VIRTUAL call: java.util.ArrayList.<init>():void A[MD:():void (c)] (LINE:399)
                	at jadx.core.utils.InsnRemover.removeSsaVar(InsnRemover.java:151)
                	at jadx.core.utils.InsnRemover.unbindResult(InsnRemover.java:116)
                	at jadx.core.utils.InsnRemover.unbindInsn(InsnRemover.java:80)
                	at jadx.core.utils.BlockUtils.replaceInsn(BlockUtils.java:1107)
                	at jadx.core.dex.visitors.ConstructorVisitor.processInvoke(ConstructorVisitor.java:97)
                	at jadx.core.dex.visitors.ConstructorVisitor.replaceInvoke(ConstructorVisitor.java:51)
                */
            /*  JADX ERROR: Method generation error
                jadx.core.utils.exceptions.JadxRuntimeException: Code variable not set in r8v0 ??
                	at jadx.core.dex.instructions.args.SSAVar.getCodeVar(SSAVar.java:237)
                	at jadx.core.codegen.MethodGen.addMethodArguments(MethodGen.java:223)
                	at jadx.core.codegen.MethodGen.addDefinition(MethodGen.java:168)
                	at jadx.core.codegen.ClassGen.addMethodCode(ClassGen.java:401)
                	at jadx.core.codegen.ClassGen.addMethod(ClassGen.java:335)
                	at jadx.core.codegen.ClassGen.lambda$addInnerClsAndMethods$3(ClassGen.java:301)
                	at java.base/java.util.stream.ForEachOps$ForEachOp$OfRef.accept(ForEachOps.java:183)
                	at java.base/java.util.ArrayList.forEach(ArrayList.java:1541)
                	at java.base/java.util.stream.SortedOps$RefSortingSink.end(SortedOps.java:395)
                	at java.base/java.util.stream.Sink$ChainedReference.end(Sink.java:258)
                */

            @Override // net.burningtnt.terracotta.TerracottaAndroidAPI.VpnServiceRequest
            public void reject() {
                atomicLong.set(TerracottaAndroidAPI.FD_REJECT);
            }
        };
        runtimeContext.vpnServiceCallback.onStartVpnService();
        long currentTimeMillis = System.currentTimeMillis();
        while (true) {
            long j = atomicLong.get();
            if (j != FD_PENDING) {
                if (j == FD_REJECT) {
                    pendingRequest = null;
                    Log.w("TerracottaAndroidAPI", "VpnService Request rejected; returning -1.");
                    return -1;
                }
                pendingRequest = null;
                int i = (int) j;
                if (i == j) {
                    return i;
                }
                throw new AssertionError("Should NOT be here.");
            }
            if (System.currentTimeMillis() - currentTimeMillis >= 30000) {
                Log.w("TerracottaAndroidAPI", "VpnService Request not fulfilled in 30s; returning -1.");
                pendingRequest = null;
                return -1;
            }
            Thread.yield();
        }
    }

    private static void assertStarted() {
        if (runtimeContext == null) {
            throw new IllegalStateException("Terracotta Android hasn't started yet.");
        }
    }
}
