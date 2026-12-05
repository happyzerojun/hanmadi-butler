import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 동시 부하 생성기(외부 도구 없이 JDK만). 요청 본문 파일(한 줄에 JSON 하나)을 돌려 가며
 * TOTAL건을 CONC개 스레드로 보낸다. 각 스레드는 응답을 받은 뒤 다음 요청을 보낸다(닫힌 루프, hey -c 와 같은 방식).
 * 출력(한 줄): conc total ok wall_s rps p50_ms p95_ms p99_ms
 * 사용: java scripts/LoadGen.java URL BODIES_FILE CONC TOTAL [WARMUP]
 */
public class LoadGen {

    public static void main(String[] args) throws Exception {
        String url = args[0];
        List<String> bodies = Files.readAllLines(Path.of(args[1]), StandardCharsets.UTF_8).stream()
                .filter(l -> !l.isBlank()).toList();
        int conc = Integer.parseInt(args[2]);
        int total = Integer.parseInt(args[3]);
        int warmup = args.length > 4 ? Integer.parseInt(args[4]) : 0;
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build();
        for (int i = 0; i < warmup; i++) {
            send(client, url, bodies.get(i % bodies.size()));
        }
        AtomicInteger next = new AtomicInteger();
        AtomicInteger ok = new AtomicInteger();
        List<Double> lat = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(conc);
        long t0 = System.nanoTime();
        List<Future<?>> fs = new ArrayList<>();
        for (int w = 0; w < conc; w++) {
            fs.add(pool.submit(() -> {
                int i;
                while ((i = next.getAndIncrement()) < total) {
                    long s = System.nanoTime();
                    int code = send(client, url, bodies.get(i % bodies.size()));
                    lat.add((System.nanoTime() - s) / 1e6);
                    if (code == 200) {
                        ok.incrementAndGet();
                    }
                }
                return null;
            }));
        }
        for (Future<?> f : fs) {
            f.get();
        }
        double wall = (System.nanoTime() - t0) / 1e9;
        pool.shutdown();
        List<Double> xs = new ArrayList<>(lat);
        Collections.sort(xs);
        System.out.printf("%d %d %d %.2f %.1f %.0f %.0f %.0f%n", conc, total, ok.get(), wall, ok.get() / wall,
                pct(xs, 50), pct(xs, 95), pct(xs, 99));
    }

    static int send(HttpClient client, String url, String body) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
            return client.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (Exception e) {
            return -1;
        }
    }

    /** bench-latency.sh와 같은 선형 보간 백분위. */
    static double pct(List<Double> xs, double p) {
        double k = (xs.size() - 1) * p / 100;
        int f = (int) k;
        int c = Math.min(f + 1, xs.size() - 1);
        return xs.get(f) + (xs.get(c) - xs.get(f)) * (k - f);
    }
}
