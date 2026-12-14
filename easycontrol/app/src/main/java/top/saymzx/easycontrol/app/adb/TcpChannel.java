package top.saymzx.easycontrol.app.adb;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;

public class TcpChannel implements AdbChannel {
    private Socket socket;
    private InputStream inputStream;
    private OutputStream outputStream;

    public TcpChannel(String host, int port) throws IOException {
        socket = new Socket();
        try {
            socket.setTcpNoDelay(true);
            socket.connect(new java.net.InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(8000);
            inputStream = socket.getInputStream();
            outputStream = socket.getOutputStream();
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    String upgrade(String host, int port, String expectedPin) throws Exception {
        javax.net.ssl.SSLSocket encrypted = WirelessIdentity.upgrade(socket, host, port, expectedPin);
        socket = encrypted;
        inputStream = encrypted.getInputStream();
        outputStream = encrypted.getOutputStream();
        return WirelessIdentity.fingerprint(encrypted.getSession().getPeerCertificates()[0]);
    }

    void finishHandshake() throws IOException {
        socket.setSoTimeout(0);
    }

    @Override
    public void write(ByteBuffer data) throws IOException {
        outputStream.write(data.array());
    }

    @Override
    public void flush() throws IOException {
        outputStream.flush();
    }

    @Override
    public ByteBuffer read(int size) throws IOException {
        byte[] buffer = new byte[size];
        int bytesRead = 0;
        while (bytesRead < size) {
            int read = inputStream.read(buffer, bytesRead, size - bytesRead);
            // 对端关闭时抛异常，避免 handleIn 用零填充缓冲无限空转（死循环 + 烧 CPU）
            if (read == -1) throw new IOException("EOF");
            bytesRead += read;
        }
        return ByteBuffer.wrap(buffer);
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (Exception ignored) {
        }
    }
}
