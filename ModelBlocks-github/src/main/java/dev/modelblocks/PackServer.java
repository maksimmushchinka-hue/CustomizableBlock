package dev.modelblocks;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Минимальный HTTP-сервер, раздающий resourcepack.zip по адресу /pack.zip */
public final class PackServer {

    private HttpServer server;
    private ExecutorService executor;
    private volatile byte[] data = new byte[0];
    private int port = -1;

    public synchronized void start(int port) throws IOException {
        if (server != null && this.port == port) return;
        stop();
        server = HttpServer.create(new InetSocketAddress(port), 0);
        executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "ModelBlocks-PackServer");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(executor);
        server.createContext("/", ex -> {
            try {
                if (!"/pack.zip".equals(ex.getRequestURI().getPath())) {
                    ex.sendResponseHeaders(404, -1);
                    return;
                }
                byte[] body = data;
                ex.getResponseHeaders().set("Content-Type", "application/zip");
                if ("HEAD".equalsIgnoreCase(ex.getRequestMethod())) {
                    ex.getResponseHeaders().set("Content-Length", String.valueOf(body.length));
                    ex.sendResponseHeaders(200, -1);
                    return;
                }
                ex.sendResponseHeaders(200, body.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(body);
                }
            } finally {
                ex.close();
            }
        });
        server.start();
        this.port = port;
    }

    public void setData(byte[] zip) {
        this.data = zip;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        port = -1;
    }

    public boolean isRunning() {
        return server != null;
    }
}
