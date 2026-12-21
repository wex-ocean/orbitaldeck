package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.NasaApodClient;
import com.orbitaldeck.dto.ApodDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ApodService {

    private static final String SOURCE_API = "APOD";
    private static final String DEFAULT_COPYRIGHT = "Public Domain (NASA)";
    private static final String DEFAULT_SERVICE_VERSION = "wp-v2";
    private static final String ITEMS_KEY = "items";
    private static final int MAX_COUNT = 25;
    private static final DateTimeFormatter YY_MM_DD = DateTimeFormatter.ofPattern("yyMMdd");

    private static final Pattern BR_OR_P_END = Pattern.compile("(?i)(?:<br\\s*/?>|</p>)");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(\\d+);");
    private static final Pattern HEX_ENTITY = Pattern.compile("&#[xX]([0-9a-fA-F]+);");
    private static final Pattern LEADING_EXPLANATION = Pattern.compile("(?i)^\\s*explanation\\s*:\\s*");
    private static final Pattern TRAILING_TOMORROW =
            Pattern.compile("(?is)(?:\\n+\\s*|\\s+)tomorrow['’]s\\s+(?:image|picture)\\s*:.*$");
    private static final Pattern LEADING_CREDIT =
            Pattern.compile("(?i)^(?:image\\s+)?(?:credit(?:\\s*(?:&|and)\\s*copyright)?|copyright)\\s*:\\s*");
    private static final Pattern IFRAME_SRC = Pattern.compile("(?i)<iframe[^>]+src=[\"']([^\"']+)[\"']");
    private static final Pattern SOURCE_SRC = Pattern.compile("(?i)<source[^>]+src=[\"']([^\"']+)[\"']");
    private static final Pattern VIDEO_SRC = Pattern.compile("(?i)<video[^>]+src=[\"']([^\"']+)[\"']");
    private static final Pattern IMG_SRC = Pattern.compile("(?i)<img[^>]+src=[\"']([^\"']+)[\"']");
    private static final Pattern IMAGE_EXT =
            Pattern.compile(".*\\.(?:jpg|jpeg|png|gif|webp|avif|svg|bmp|tif|tiff)$");

    private final NasaApodClient nasaApodClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public ApodService(
            NasaApodClient nasaApodClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.nasaApodClient = nasaApodClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<List<ApodDto>> getApod(LocalDate date, Integer count) {
        if (date != null && count != null) {
            throw new BadRequestException("Parameters 'date' and 'count' cannot be combined.");
        }
        if (count != null && (count < 1 || count > MAX_COUNT)) {
            throw new BadRequestException("Parameter 'count' must be between 1 and 25.");
        }

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        int maxItems = count != null ? count : 1;
        String cacheName = (date != null && date.isBefore(todayUtc))
                ? CacheNames.APOD_HISTORICAL
                : CacheNames.APOD_TODAY;
        String cacheKey = count != null
                ? "count:" + count
                : "date:" + (date != null ? date : todayUtc);

        Map<String, Object> cached = cacheHelper.get(cacheName, cacheKey, Map.class).orElse(null);
        if (cached != null) {
            return new TelemetryEnvelope<>(mapItems(cached, maxItems), SOURCE_API, Instant.now(), false);
        }

        LocalDate snapshotDate = date != null ? date : todayUtc;
        ResilientResult<Map<String, Object>> result = resilienceExecutor.executePublicUpstreamCall(
                "apod",
                () -> {
                    List<Map<String, Object>> rawItems = fetchUpstreamItems(date, count, todayUtc);
                    List<Map<String, Object>> sanitizedItems = rawItems.stream()
                            .map(ApodService::sanitizeRawItem)
                            .toList();
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put(ITEMS_KEY, new ArrayList<>(sanitizedItems));
                    if (!sanitizedItems.isEmpty()) {
                        snapshotService.saveSnapshot(SOURCE_API, snapshotDate, payload);
                    }
                    return payload;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(cacheName, cacheKey, result.value());
        }

        return new TelemetryEnvelope<>(
                mapItems(result.value(), maxItems),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private List<Map<String, Object>> fetchUpstreamItems(LocalDate date, Integer count, LocalDate todayUtc) {
        if (count != null) {
            List<Map<String, Object>> items = nasaApodClient.getRecentApods(1, count);
            return items != null ? items : List.of();
        }
        if (date == null) {
            List<Map<String, Object>> items = nasaApodClient.getRecentApods(1, 1);
            return items != null ? items : List.of();
        }
        try {
            Map<String, Object> item = nasaApodClient.getApodByCode(date.format(YY_MM_DD));
            return item != null ? List.of(item) : List.of();
        } catch (HttpClientErrorException.NotFound ex) {
            if (!date.isBefore(todayUtc)) {
                List<Map<String, Object>> fallback = nasaApodClient.getRecentApods(1, 1);
                return fallback != null ? fallback : List.of();
            }
            throw ex;
        }
    }

    private static Map<String, Object> sanitizeRawItem(Map<String, Object> raw) {
        String mediaType = NasaPayloadMapper.asNonBlankString(raw.get("media_type"), "image")
                .toLowerCase(Locale.ROOT);
        String basicHtml = NasaPayloadMapper.asString(raw.get("basic_html"));
        String rawUrl = NasaPayloadMapper.asNonBlankString(raw.get("url"), null);
        String rawHdUrl = NasaPayloadMapper.asNonBlankString(raw.get("hdurl"), null);

        String resolvedUrl = resolveMediaUrl(mediaType, rawUrl, rawHdUrl, basicHtml);
        String resolvedHdUrl = "image".equals(mediaType)
                ? (rawHdUrl != null ? rawHdUrl : resolvedUrl)
                : rawHdUrl;

        Map<String, Object> cleaned = new LinkedHashMap<>();
        cleaned.put("date", raw.get("date"));
        cleaned.put("title", raw.get("title"));
        cleaned.put("explanation", raw.get("explanation"));
        cleaned.put("media_type", mediaType);
        cleaned.put("url", resolvedUrl);
        cleaned.put("hdurl", resolvedHdUrl);
        cleaned.put("copyright", raw.get("copyright"));
        cleaned.put("credit", raw.get("credit"));
        cleaned.put("service_version", NasaPayloadMapper.asNonBlankString(raw.get("service_version"), DEFAULT_SERVICE_VERSION));
        return cleaned;
    }

    private static List<ApodDto> mapItems(Map<String, Object> payload, int maxItems) {
        return NasaPayloadMapper.asMapList(payload.get(ITEMS_KEY)).stream()
                .limit(maxItems)
                .map(ApodService::toApodDto)
                .toList();
    }

    private static ApodDto toApodDto(Map<String, Object> raw) {
        String mediaType = NasaPayloadMapper.asNonBlankString(raw.get("media_type"), "image")
                .toLowerCase(Locale.ROOT);
        String basicHtml = NasaPayloadMapper.asString(raw.get("basic_html"));
        String rawUrl = NasaPayloadMapper.asNonBlankString(raw.get("url"), null);
        String rawHdUrl = NasaPayloadMapper.asNonBlankString(raw.get("hdurl"), null);

        String resolvedUrl = resolveMediaUrl(mediaType, rawUrl, rawHdUrl, basicHtml);
        String resolvedHdUrl = "image".equals(mediaType)
                ? (rawHdUrl != null ? rawHdUrl : resolvedUrl)
                : rawHdUrl;

        String title = cleanInlineText(NasaPayloadMapper.asString(raw.get("title")));
        String explanation = cleanExplanation(NasaPayloadMapper.asString(raw.get("explanation")));

        String copyright = cleanAttribution(NasaPayloadMapper.asString(raw.get("copyright")));
        if (copyright == null) {
            copyright = cleanAttribution(NasaPayloadMapper.asString(raw.get("credit")));
        }
        if (copyright == null) {
            copyright = DEFAULT_COPYRIGHT;
        }

        return new ApodDto(
                NasaPayloadMapper.asLocalDate(raw.get("date")),
                title,
                explanation,
                mediaType,
                resolvedUrl,
                resolvedHdUrl,
                copyright,
                NasaPayloadMapper.asNonBlankString(raw.get("service_version"), DEFAULT_SERVICE_VERSION)
        );
    }

    private static String resolveMediaUrl(String mediaType, String rawUrl, String rawHdUrl, String basicHtml) {
        if ("image".equals(mediaType)) {
            if (isDirectImageAssetUrl(rawUrl)) {
                return rawUrl;
            }
            if (isDirectImageAssetUrl(rawHdUrl)) {
                return rawHdUrl;
            }
            String imgFromHtml = extractFirstMatch(IMG_SRC, basicHtml);
            if (imgFromHtml != null) {
                return imgFromHtml;
            }
            return rawHdUrl != null ? rawHdUrl : rawUrl;
        }

        if (rawUrl != null && !isHtmlArticleUrl(rawUrl)) {
            return rawUrl;
        }
        String iframeUrl = extractFirstMatch(IFRAME_SRC, basicHtml);
        if (iframeUrl != null) {
            return iframeUrl;
        }
        String sourceUrl = extractFirstMatch(SOURCE_SRC, basicHtml);
        if (sourceUrl != null) {
            return sourceUrl;
        }
        String videoUrl = extractFirstMatch(VIDEO_SRC, basicHtml);
        if (videoUrl != null) {
            return videoUrl;
        }
        return rawUrl;
    }

    private static boolean isDirectImageAssetUrl(String url) {
        if (url == null || url.isBlank() || isHtmlArticleUrl(url)) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        int queryIdx = lower.indexOf('?');
        if (queryIdx >= 0) {
            lower = lower.substring(0, queryIdx);
        }
        int hashIdx = lower.indexOf('#');
        if (hashIdx >= 0) {
            lower = lower.substring(0, hashIdx);
        }
        return IMAGE_EXT.matcher(lower).matches()
                || lower.contains("assets.science.nasa.gov")
                || lower.contains("apod.nasa.gov/apod/image/");
    }

    private static boolean isHtmlArticleUrl(String url) {
        return url != null && url.toLowerCase(Locale.ROOT).contains("/image-article/");
    }

    private static String extractFirstMatch(Pattern pattern, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            String found = matcher.group(1);
            return (found == null || found.isBlank()) ? null : found.trim();
        }
        return null;
    }

    private static String cleanExplanation(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String withNewlines = BR_OR_P_END.matcher(raw).replaceAll("\n");
        String stripped = HTML_TAG.matcher(withNewlines).replaceAll("");
        String decoded = decodeHtmlEntities(stripped);
        String noLeadingLabel = LEADING_EXPLANATION.matcher(decoded).replaceFirst("");
        String noTrailingTomorrow = TRAILING_TOMORROW.matcher(noLeadingLabel).replaceFirst("");

        String[] lines = noTrailingTomorrow.split("\\r?\\n");
        StringBuilder out = new StringBuilder();
        boolean lastBlank = true;
        for (String line : lines) {
            String normalized = line.replaceAll("[ \\t\\u00A0]+", " ").trim();
            if (normalized.isEmpty()) {
                if (!lastBlank) {
                    out.append("\n\n");
                    lastBlank = true;
                }
            } else {
                if (!out.isEmpty() && !lastBlank) {
                    out.append('\n');
                }
                out.append(normalized);
                lastBlank = false;
            }
        }
        return out.toString().trim();
    }

    private static String cleanInlineText(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String stripped = HTML_TAG.matcher(raw).replaceAll("");
        String decoded = decodeHtmlEntities(stripped);
        return decoded.replaceAll("[\\s\\u00A0]+", " ").trim();
    }

    private static String cleanAttribution(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String inline = cleanInlineText(raw);
        if (inline == null || inline.isBlank()) {
            return null;
        }
        String cleaned = LEADING_CREDIT.matcher(inline).replaceFirst("").trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static String decodeHtmlEntities(String input) {
        String s = input
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&ndash;", "–")
                .replace("&mdash;", "—")
                .replace("&rsquo;", "’")
                .replace("&lsquo;", "‘")
                .replace("&ldquo;", "“")
                .replace("&rdquo;", "”")
                .replace("&hellip;", "…");

        Matcher decMatcher = NUMERIC_ENTITY.matcher(s);
        StringBuilder decSb = new StringBuilder();
        while (decMatcher.find()) {
            int codePoint = Integer.parseInt(decMatcher.group(1));
            String replacement = Character.isValidCodePoint(codePoint)
                    ? new String(Character.toChars(codePoint))
                    : decMatcher.group(0);
            decMatcher.appendReplacement(decSb, Matcher.quoteReplacement(replacement));
        }
        decMatcher.appendTail(decSb);

        Matcher hexMatcher = HEX_ENTITY.matcher(decSb.toString());
        StringBuilder hexSb = new StringBuilder();
        while (hexMatcher.find()) {
            int codePoint = Integer.parseInt(hexMatcher.group(1), 16);
            String replacement = Character.isValidCodePoint(codePoint)
                    ? new String(Character.toChars(codePoint))
                    : hexMatcher.group(0);
            hexMatcher.appendReplacement(hexSb, Matcher.quoteReplacement(replacement));
        }
        hexMatcher.appendTail(hexSb);

        return hexSb.toString();
    }
}
