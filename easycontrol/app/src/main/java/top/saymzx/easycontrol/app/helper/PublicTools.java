package top.saymzx.easycontrol.app.helper;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Pair;
import android.view.Display;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import top.saymzx.easycontrol.app.R;
import top.saymzx.easycontrol.app.adb.AdbBase64;
import top.saymzx.easycontrol.app.adb.AdbKeyPair;
import top.saymzx.easycontrol.app.entity.AppData;

public class PublicTools {

    // DP转PX
    public static int dp2px(Float dp) {
        return (int) (dp * getScreenSize().density);
    }

    // 解析地址
    public static String getIp(String address) throws IOException {
        if (address.contains("*")) {
            if (address.equals("*gateway*")) address = getGateway();
            if (address.contains("*netAddress*"))
                address = address.replace("*netAddress*", getNetAddress());
        } else address = InetAddress.getByName(address).getHostAddress();
        return address;
    }

    // 获取IP地址
    public static Pair<ArrayList<String>, ArrayList<String>> getLocalIp() {
        ArrayList<String> ipv4Addresses = new ArrayList<>();
        ArrayList<String> ipv6Addresses = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> networkInterfaces = NetworkInterface.getNetworkInterfaces();
            while (networkInterfaces.hasMoreElements()) {
                NetworkInterface networkInterface = networkInterfaces.nextElement();
                Enumeration<InetAddress> inetAddresses = networkInterface.getInetAddresses();
                while (inetAddresses.hasMoreElements()) {
                    InetAddress inetAddress = inetAddresses.nextElement();
                    if (!inetAddress.isLoopbackAddress()) {
                        if (inetAddress instanceof Inet4Address)
                            ipv4Addresses.add(inetAddress.getHostAddress());
                        else if (inetAddress instanceof Inet6Address && !inetAddress.isLinkLocalAddress())
                            ipv6Addresses.add("[" + inetAddress.getHostAddress() + "]");
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return new Pair<>(ipv4Addresses, ipv6Addresses);
    }

    // 获取网关地址
    private static String getGateway() throws IOException {
        return decodeIntToIp(wifiGateway(), 4);
    }

    private static String getNetAddress() throws IOException {
        return decodeIntToIp(wifiGateway(), 3);
    }

    private static int wifiGateway() throws IOException {
        android.net.DhcpInfo dhcp = AppData.wifiManager.getDhcpInfo();
        if (dhcp == null || dhcp.gateway == 0) {
            throw new IOException(AppData.applicationContext.getString(R.string.toast_connect_network_error));
        }
        return dhcp.gateway;
    }

    // 解析地址
    private static String decodeIntToIp(int ip, int len) {
        if (len < 1 || len > 4) return "";
        StringBuilder builder = new StringBuilder();
        builder.append(ip & 0xff);
        if (len > 1) {
            builder.append(".");
            builder.append((ip >> 8) & 0xff);
            if (len > 2) {
                builder.append(".");
                builder.append((ip >> 16) & 0xff);
                if (len > 3) {
                    builder.append(".");
                    builder.append((ip >> 24) & 0xff);
                }
            }
        }
        return builder.toString();
    }

    // 日志
    public static void logToast(String type, String msg, boolean showToast) {
        Log.e("Easycontrol_" + type, msg);
        if (showToast)
            AppData.uiHandler.post(() -> Toast.makeText(AppData.applicationContext, type + ":" + msg, Toast.LENGTH_SHORT).show());
    }

    // 获取密钥文件
    public static Pair<File, File> getAdbKeyFile(Context context) {
        return new Pair<>(new File(context.getApplicationContext().getFilesDir(), "public.key"), new File(context.getApplicationContext().getFilesDir(), "private.key"));
    }

    // 读取密钥
    public static AdbKeyPair readAdbKeyPair() {
        try {
            AdbKeyPair.setAdbBase64(new AdbBase64() {
                @Override
                public String encodeToString(byte[] data) {
                    return Base64.encodeToString(data, Base64.DEFAULT);
                }

                @Override
                public byte[] decode(byte[] data) {
                    return Base64.decode(data, Base64.DEFAULT);
                }
            });
            Pair<File, File> adbKeyFile = PublicTools.getAdbKeyFile(AppData.applicationContext);
            if (!adbKeyFile.first.isFile() || !adbKeyFile.second.isFile())
                AdbKeyPair.generate(adbKeyFile.first, adbKeyFile.second);
            return AdbKeyPair.read(adbKeyFile.first, adbKeyFile.second);
        } catch (Exception ignored) {
            return reGenerateAdbKeyPair();
        }
    }

    // 生成密钥
    public static AdbKeyPair reGenerateAdbKeyPair() {
        try {
            Pair<File, File> adbKeyFile = PublicTools.getAdbKeyFile(AppData.applicationContext);
            AdbKeyPair.generate(adbKeyFile.first, adbKeyFile.second);
            return AdbKeyPair.read(adbKeyFile.first, adbKeyFile.second);
        } catch (Exception ignored) {
            return null;
        }
    }

    // 获取设备当前分辨率
    public static DisplayMetrics getScreenSize() {
        DisplayMetrics screenSize = new DisplayMetrics();
        Display display = AppData.windowManager.getDefaultDisplay();
        display.getRealMetrics(screenSize);
        return screenSize;
    }

    // 扫描局域网设备
    public static List<String> scanAddress() {
        List<String> scannedAddresses = Collections.synchronizedList(new ArrayList<>());
        ExecutorService executor = Executors.newFixedThreadPool(32);
        ConnectivityManager connectivity = AppData.applicationContext.getSystemService(ConnectivityManager.class);
        for (Network network : connectivity.getAllNetworks()) {
            NetworkCapabilities capabilities = connectivity.getNetworkCapabilities(network);
            LinkProperties properties = connectivity.getLinkProperties(network);
            if (capabilities == null || properties == null
                    || !(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            for (LinkAddress link : properties.getLinkAddresses()) {
                if (!(link.getAddress() instanceof Inet4Address) || link.getPrefixLength() >= 31) continue;
                int ownAddress = ByteBuffer.wrap(link.getAddress().getAddress()).getInt();
                int subnet = ownAddress & (-1 << (32 - Math.max(24, link.getPrefixLength())));
                int hostCount = 1 << (32 - Math.max(24, link.getPrefixLength()));
                for (int i = 1; i < hostCount - 1; i++) {
                    int target = subnet + i;
                    executor.execute(() -> {
                        try (Socket socket = network.getSocketFactory().createSocket()) {
                            InetAddress address = InetAddress.getByAddress(ByteBuffer.allocate(4).putInt(target).array());
                            socket.connect(new InetSocketAddress(address, 5555), 800);
                            String label = target == ownAddress
                                    ? " (" + AppData.applicationContext.getString(R.string.main_scan_device_local) + ")" : "";
                            scannedAddresses.add(address.getHostAddress() + label);
                        } catch (IOException ignored) {
                        }
                    });
                }
            }
        }
        executor.shutdown();
        try {
            while (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
            }
        } catch (InterruptedException ignored) {
        }
        return scannedAddresses;
    }

    // 检查悬浮窗权限（兼容安卓6以下部分国产ROM检测不准的问题）
    public static boolean checkOverlayPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(context);
        }
        // 安卓6以下通过AppOpsManager检测
        try {
            Object appOps = context.getSystemService(Context.APP_OPS_SERVICE);
            Class<?> appOpsClass = Class.forName("android.app.AppOpsManager");
            java.lang.reflect.Method checkOpNoThrow = appOpsClass.getMethod("checkOpNoThrow", int.class, int.class, String.class);
            // OP_SYSTEM_ALERT_WINDOW = 24
            int result = (int) checkOpNoThrow.invoke(appOps, 24, android.os.Process.myUid(), context.getPackageName());
            return result == 0; // MODE_ALLOWED = 0
        } catch (Exception ignored) {
            return true; // 检测失败默认允许
        }
    }

    // 检查设备是否支持指定解码器
    public static boolean isDecoderSupport(String mime) {
        try {
            android.media.MediaCodecList codecList = new android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS);
            for (android.media.MediaCodecInfo codecInfo : codecList.getCodecInfos()) {
                if (!codecInfo.isEncoder()) {
                    for (String type : codecInfo.getSupportedTypes()) {
                        if (type.equalsIgnoreCase(mime)) return true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

}