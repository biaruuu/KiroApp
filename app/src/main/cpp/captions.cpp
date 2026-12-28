#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <exception>
#include <utility>
#include <string>
#include <string_view>
#include <vector>

// Parse a complete external file once, on Media3's loader thread. Keep cue times
// in integer milliseconds. Embedded samples and positioned ASS/TTML stay with Media3.
namespace {
using View = std::string_view;
constexpr size_t limit = 4 * 1024 * 1024;
View trim(View s) {
    const auto a = s.find_first_not_of(" \t\r\n");
    return a == View::npos ? View{} : s.substr(a, s.find_last_not_of(" \t\r\n") - a + 1);
}

int number(View value) {
    if (value.empty() || value.size() > 5) return -1;
    int n = 0;
    for (char c : value) {
        if (c < '0' || c > '9') return -1;
        n = n * 10 + c - '0';
    }
    return n;
}

int64_t timeMs(View s) {
    s = trim(s);
    const auto first = s.find(':');
    if (first == View::npos) return -1;
    const auto last = s.rfind(':');
    const int h = first == last ? 0 : number(s.substr(0, first));
    const auto mStart = first == last ? 0 : first + 1;
    const int m = number(s.substr(mStart, last - mStart));
    s.remove_prefix(last + 1);
    const auto point = s.find_first_of(".,");
    const int sec = number(s.substr(0, point));
    if (h < 0 || m < 0 || sec < 0 || sec > 59 || (first != last && m > 59)) return -1;
    int fraction = 0;
    if (point != View::npos) {
        const auto digits = s.substr(point + 1, 3);
        fraction = number(digits);
        if (fraction < 0) return -1;
        for (size_t i = digits.size(); i < 3; ++i) fraction *= 10;
    }
    return ((h * 60LL + m) * 60 + sec) * 1000 + fraction;
}

std::string stamp(int64_t t) {
    char str[32];
    std::snprintf(str, sizeof(str), "%02lld:%02d:%02d.%03d", static_cast<long long>(t / 3600000),
                  int(t / 60000 % 60), int(t / 1000 % 60), int(t % 1000));
    return str;
}

std::string normalize(std::string text) {
    size_t n = 0;
    for (size_t i = 0; i < text.size(); ++i) {
        if (text[i] == '\r' && i + 1 < text.size() && text[i + 1] == '\n') continue;
        text[n++] = text[i] == '\r' ? '\n' : text[i];
    }
    text.resize(n);
    const View src = trim(text);
    if (src.empty() || src.front() == '<' || src.find("[Events]") != View::npos) return text;
    const bool vtt = src.substr(0, 6) == "WEBVTT";
    const bool arrows = src.find("-->") != View::npos;
    std::string result = vtt ? "" : "WEBVTT\n\n";
    struct Lyric { int64_t at; View line; };
    std::vector<Lyric> lyrics;
    int offset = 0;
    size_t lyricBytes = 0;
    bool timed = false;
    bool separated = false; // a blank line since the last timestamp
    View rest = src;
    while (!rest.empty()) {
        const auto end = rest.find('\n');
        View line = trim(rest.substr(0, end));
        rest = end == View::npos ? View{} : rest.substr(end + 1);
        if (!arrows && !line.empty() && line.front() == '[') {
            if (line.substr(0, 8) == "[offset:" && line.back() == ']') {
                View val = line.substr(8, line.size() - 9);
                const bool minus = !val.empty() && val.front() == '-';
                if (minus || (!val.empty() && val.front() == '+')) val.remove_prefix(1);
                const int delta = number(val);
                if (delta >= 0) offset = minus ? -delta : delta;
            }
            int64_t tags[16];
            size_t count = 0;
            while (count < 16 && !line.empty() && line.front() == '[') {
                auto close = line.find(']');
                if (close == View::npos) break;
                auto at = timeMs(line.substr(1, close - 1));
                if (at < 0) break;
                tags[count++] = at;
                line.remove_prefix(close + 1);
            }
            for (size_t j = 0; j < count; ++j) {
                lyricBytes += line.size() + 48;
                if (lyricBytes > limit || lyrics.size() >= 30000) return {};
                lyrics.push_back({tags[j], line});
            }
            if (count || !lyrics.empty()) continue;
        }
        // YouTube SBV uses a comma between the two dot-fraction timestamps.
        const auto sep = line.find(arrows ? "-->" : ",");
        if (sep != View::npos && sep < 24 && line.find(':') < sep) {
            const auto from = timeMs(line.substr(0, sep));
            const auto tail = trim(line.substr(sep + (arrows ? 3 : 1)));
            const auto space = tail.find_first_of(" \t");
            const auto to = timeMs(tail.substr(0, space));
            if (from >= 0 && to > from) {
                // Missing separator after the WebVTT header or between dialogue
                // blocks would otherwise swallow the next timestamp as text.
                if (vtt && !timed && result.size() >= 2 && result[result.size()-2] != '\n' &&
                    result.find('\n') == result.size() - 1) result += '\n';
                if (!vtt && timed && result.size() >= 2 && result[result.size() - 2] != '\n') result += '\n';
                if (vtt && timed && !separated) result += '\n';
                separated = false;
                result += stamp(from) + " --> " + stamp(to);
                if (space != View::npos) result.append(tail.substr(space));
                if (!vtt && rest.substr(0, 4) == "{\\an" && rest.size() >= 6 && rest[5] == '}') {
                    const char anchor = rest[4];
                    if (anchor >= '7' && anchor <= '9') result += " line:5%";
                    else if (anchor >= '4' && anchor <= '6') result += " line:50%";
                    if (anchor == '1' || anchor == '4' || anchor == '7') result += " align:start";
                    if (anchor == '3' || anchor == '6' || anchor == '9') result += " align:end";
                    rest.remove_prefix(6);
                }
                result += '\n';
                timed = true;
                continue;
            }
        }
        // Ignore SubRip sequence numbers only when the following line is a timestamp.
        if (!vtt && number(line) >= 0 && rest.substr(0, 32).find("-->") < rest.find('\n')) continue;
        // Leave text, VTT cue identifiers, inline styling and positioning intact.
        if (line.empty()) separated = true;
        result.append(line);
        result += '\n';
        if (result.size() > limit * 2) return {};
    }
    if (!timed && !lyrics.empty()) {
        std::stable_sort(lyrics.begin(), lyrics.end(), [](const Lyric& a, const Lyric& b) { return a.at < b.at; });
        result = "WEBVTT\n\n";
        for (size_t i = 0; i < lyrics.size(); ++i) {
            const auto& entry = lyrics[i];
            const auto end = i + 1 < lyrics.size() ? lyrics[i + 1].at : entry.at + 4000;
            const auto start = std::max<int64_t>(0, entry.at - offset);
            if (entry.line.empty() || end - offset <= start) continue;
            result += stamp(start) + " --> " + stamp(end - offset) + "\n";
            result.append(entry.line);
            result += "\n\n";
        }
        return result;
    }
    return timed ? result : text;
}
} // namespace

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_biaruuu_kiro_data_stream_CaptionFiles_normalizeNative(JNIEnv* env, jobject, jbyteArray bytes) {
    if (!bytes) return nullptr;
    const auto len = env->GetArrayLength(bytes);
    if (len <= 0 || size_t(len) > limit) return nullptr;
    try {
        std::string input(len, '\0');
        env->GetByteArrayRegion(bytes, 0, len, reinterpret_cast<jbyte*>(input.data()));
        if (env->ExceptionCheck()) return nullptr;
        const auto output = normalize(std::move(input));
        if (output.empty()) return nullptr;
        auto result = env->NewByteArray(static_cast<jsize>(output.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(output.size()),
                                             reinterpret_cast<const jbyte*>(output.data()));
        return result;
    } catch (const std::exception&) {
        return nullptr;
    }
}
