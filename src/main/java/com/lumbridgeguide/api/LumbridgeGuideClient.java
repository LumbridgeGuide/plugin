package com.lumbridgeguide.api;

import com.google.gson.Gson;
import com.lumbridgeguide.LumbridgeGuideConfig;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import javax.annotation.Nonnull;
import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;

@Slf4j
@Singleton
public class LumbridgeGuideClient {

    private static final String API_KEY_HEADER = "X-API-Key";
    private static final String API_BASE_PROPERTY = "lumbridgeguide.api.base";
    private static final String DEFAULT_API_BASE_URL = "https://api.lumbridge.guide/api";
    private static final String WEB_BASE_PROPERTY = "lumbridgeguide.web.base";
    private static final String DEFAULT_WEB_BASE_URL = "https://lumbridge.guide";

    private static final MediaType JSON_MEDIA_TYPE =
            MediaType.parse("application/json; charset=utf-8");
    private static final MediaType PNG_MEDIA_TYPE = MediaType.parse("image/png");

    private final OkHttpClient httpClient;
    private final Gson gson;
    private final LumbridgeGuideConfig config;
    private final HttpUrl apiBaseUrl;

    @Inject
    public LumbridgeGuideClient(OkHttpClient httpClient, Gson gson, LumbridgeGuideConfig config) {
        this.httpClient = httpClient.newBuilder().followRedirects(false).build();
        this.gson = gson;
        this.config = config;
        this.apiBaseUrl = HttpUrl.get(System.getProperty(API_BASE_PROPERTY, DEFAULT_API_BASE_URL));
    }

    public static String websiteUrl() {
        return System.getProperty(WEB_BASE_PROPERTY, DEFAULT_WEB_BASE_URL);
    }

    private HttpUrl resolveUrl(String path) {
        return apiBaseUrl.newBuilder().addPathSegments(path.substring(1)).build();
    }

    public boolean hasApiKey() {
        String apiKey = config.apiKey();
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    public void get(String path, Consumer<ApiResponse> onSuccess, Consumer<ApiResponse> onFailure) {
        Request request = newRequestBuilder(resolveUrl(path))
                .get()
                .build();
        executeAsync(request, onSuccess, onFailure);
    }

    public void post(String path, Object body, Consumer<ApiResponse> onSuccess, Consumer<ApiResponse> onFailure) {
        Request request = newRequestBuilder(resolveUrl(path))
                .post(jsonBody(body))
                .build();
        executeAsync(request, onSuccess, onFailure);
    }

    public void postImage(String path, Map<String, String> fields, String imagePart, byte[] png,
                          Consumer<ApiResponse> onSuccess, Consumer<ApiResponse> onFailure) {
        MultipartBody.Builder body = new MultipartBody.Builder().setType(MultipartBody.FORM);
        fields.forEach(body::addFormDataPart);
        body.addFormDataPart(imagePart, imagePart + ".png", RequestBody.create(PNG_MEDIA_TYPE, png));
        Request request = newRequestBuilder(resolveUrl(path))
                .post(body.build())
                .build();
        executeAsync(request, onSuccess, onFailure);
    }

    public <T> T deserialize(String json, Class<T> clazz) {
        return gson.fromJson(json, clazz);
    }

    public String failureMessage(ApiResponse response, String fallback) {
        if (response.getStatusCode() == ApiResponse.NETWORK_ERROR) {
            return "Couldn't reach Lumbridge Guide";
        }
        if (response.getStatusCode() == 401) {
            return "Check your plugin key in the plugin settings";
        }
        ApiErrorData error = parseError(response);
        return error != null && error.getMessage() != null
                ? error.getMessage()
                : fallback + " (" + response.getStatusCode() + ")";
    }

    public ApiErrorData parseError(ApiResponse response) {
        try {
            return deserialize(response.getBody(), ApiErrorData.class);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private RequestBody jsonBody(Object body) {
        return RequestBody.create(JSON_MEDIA_TYPE, gson.toJson(body));
    }

    private Request.Builder newRequestBuilder(HttpUrl url) {
        Request.Builder requestBuilder = new Request.Builder()
                .url(url)
                .header("Accept", "application/json");

        if (hasApiKey()) {
            requestBuilder.header(API_KEY_HEADER, config.apiKey().trim());
        }
        return requestBuilder;
    }

    private void executeAsync(Request request, Consumer<ApiResponse> onSuccess, Consumer<ApiResponse> onFailure) {
        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@Nonnull Call call, @Nonnull IOException exception) {
                log.debug("Request to {} failed", request.url().encodedPath(), exception);
                onFailure.accept(new ApiResponse(ApiResponse.NETWORK_ERROR, ""));
            }

            @Override
            public void onResponse(@Nonnull Call call, @Nonnull Response response) {
                try {
                    deliver(read(response), response.isSuccessful(), request.url().encodedPath(), onSuccess, onFailure);
                } catch (IOException exception) {
                    onFailure(call, exception);
                }
            }
        });
    }

    private static ApiResponse read(Response response) throws IOException {
        try (ResponseBody responseBody = response.body()) {
            String bodyContent = responseBody != null ? responseBody.string() : "";
            return new ApiResponse(response.code(), bodyContent);
        }
    }

    private static void deliver(ApiResponse response, boolean successful, String path,
                                Consumer<ApiResponse> onSuccess, Consumer<ApiResponse> onFailure) {
        if (!successful) {
            onFailure.accept(response);
            return;
        }

        try {
            onSuccess.accept(response);
        } catch (RuntimeException exception) {
            log.warn("Couldn't handle the response from {}", path, exception);
            onFailure.accept(new ApiResponse(response.getStatusCode(), ""));
        }
    }
}
