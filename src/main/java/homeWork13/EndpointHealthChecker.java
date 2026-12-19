package homeWork13;

import com.sun.net.httpserver.HttpServer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;

public class EndpointHealthChecker {
    private EndpointHealthChecker() {
    }

    public static void checkAll(List<String> urls, Path logFile) throws IOException, InterruptedException {
        Path parent = logFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Duration timeout = Duration.ofSeconds(3);
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(timeout).build();
             BufferedWriter log = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                     StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (String url : urls) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(timeout).GET().build();
                String result;
                try {
                    int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                    result = (status >= 200 && status <= 299 ? "UP" : "DOWN") + " (" + status + ")";
                } catch (HttpTimeoutException e) {
                    result = "TIMEOUT";
                } catch (IOException e) {
                    result = "ERROR";
                }
                log.write(url + " -> " + result);
                log.newLine();
            }
        }
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        Path directory = Files.createTempDirectory("health");
        Path log = directory.resolve("health.log");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/fail", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(4000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            int closedPort;
            try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))) {
                closedPort = socket.getLocalPort();
            }
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            checkAll(List.of(base + "/ok", base + "/fail", base + "/slow",
                    "http://127.0.0.1:" + closedPort + "/down"), log);
            System.out.print(Files.readString(log, StandardCharsets.UTF_8));
        } finally {
            server.stop(0);
            Files.deleteIfExists(log);
            Files.deleteIfExists(directory);
        }
    }
}
