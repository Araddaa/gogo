package com.gogo.ai;

import com.google.gson.*;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;

/** Bounded OpenAI-compatible llama.cpp client: loopback only, except the keyed Gamgam endpoint. Deadline includes the response body. */
public final class TarotSlmClient {
    private static final HttpClient CLIENT=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final HttpClient REMOTE=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public interface Gateway {
        JsonObject complete(String system, JsonObject input, long deadlineNanos) throws Exception;
    }
    public static Gateway gateway(String endpoint, String model) {
        URI uri = localUri(endpoint);
        return (system, input, deadline) -> {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new TimeoutException();
            JsonObject body = new JsonObject(); body.addProperty("model", model);
            JsonArray messages = new JsonArray();
            for (String[] message : List.of(new String[]{"system", system}, new String[]{"user", input.toString()})) {
                JsonObject row = new JsonObject(); row.addProperty("role", message[0]); row.addProperty("content", message[1]); messages.add(row);
            }
            body.add("messages", messages); body.addProperty("stream", false);
            body.addProperty("temperature", 0.2); body.addProperty("max_tokens", 768);
            JsonObject format = new JsonObject(); format.addProperty("type", "json_object"); body.add("response_format", format);
            JsonObject template = new JsonObject(); template.addProperty("enable_thinking", false); body.add("chat_template_kwargs", template);
            JsonObject envelope = postJson(uri,body,deadline,"",CLIENT);
            JsonObject choice = envelope.getAsJsonArray("choices").get(0).getAsJsonObject();
            if (choice.has("finish_reason") && !"stop".equals(choice.get("finish_reason").getAsString()))
                throw new IllegalArgumentException("Incomplete SLM output");
            String content = choice.getAsJsonObject("message").get("content").getAsString();
            return JsonParser.parseString(content).getAsJsonObject();
        };
    }
    public static JsonObject postJson(String endpoint,JsonObject body,long deadline)throws Exception {
        return postJson(localUri(endpoint),body,deadline,"",CLIENT);
    }
    /**
     * The Gamgam chat server: on this PC (http, loopback), or on Colab behind an https tunnel (ai/start-colab-mascot.ps1).
     * A remote endpoint is only used with its shared key (GOGO_MASCOT_SLM_KEY), sent as X-Gamgam-Key.
     */
    public static JsonObject postJson(String endpoint,JsonObject body,long deadline,String key)throws Exception {
        URI uri=mascotUri(endpoint,key);
        return postJson(uri,body,deadline,key==null?"":key.strip(),isLocal(uri)?CLIENT:REMOTE);
    }
    static URI mascotUri(String endpoint,String key){
        URI uri=URI.create(endpoint);
        if(isLocal(uri))return localUri(endpoint);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)
            throw new IllegalArgumentException("A remote SLM endpoint must be a plain HTTPS URL");
        if(key==null||key.strip().length()<16)throw new IllegalArgumentException("A remote SLM endpoint needs GOGO_MASCOT_SLM_KEY");
        return uri;
    }
    private static boolean isLocal(URI uri){return Set.of("localhost","127.0.0.1","[::1]","::1").contains(uri.getHost());}
    private static URI localUri(String endpoint){
        URI uri=URI.create(endpoint);
        if (!"http".equals(uri.getScheme()) || !Set.of("localhost", "127.0.0.1", "[::1]", "::1").contains(uri.getHost())
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null)
            throw new IllegalArgumentException("SLM endpoint must be a local HTTP URL");
        return uri;
    }
    private static JsonObject postJson(URI uri,JsonObject body,long deadline,String key,HttpClient client)throws Exception {
            long remaining=deadline-System.nanoTime();if(remaining<=0)throw new TimeoutException();
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(Duration.ofNanos(remaining))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
            if (!key.isEmpty()) builder.header("X-Gamgam-Key", key);
            var future = client.sendAsync(builder.build(), info -> new LimitedBody());
            HttpResponse<String> response;
            try { response = future.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS); }
            catch (Exception e) { future.cancel(true); throw e; }
            if (response.statusCode() != 200) throw new IllegalStateException("SLM HTTP error");
            return JsonParser.parseString(response.body()).getAsJsonObject();
    }
    private static final class LimitedBody implements HttpResponse.BodySubscriber<String> {
        private final CompletableFuture<String> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        public CompletionStage<String> getBody() { return result; }
        public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (bytes.size() + buffer.remaining() > 65536) {
                    subscription.cancel(); result.completeExceptionally(new IllegalArgumentException("SLM response too large")); return;
                }
                byte[] chunk = new byte[buffer.remaining()]; buffer.get(chunk); bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        public void onError(Throwable error) { result.completeExceptionally(error); }
        public void onComplete() { result.complete(bytes.toString(StandardCharsets.UTF_8)); }
    }
    private TarotSlmClient() {}
}
