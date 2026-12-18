namespace OpenTransit.Compiler;

public static class HelperFunctions {
    public static bool TryParseTimeToMinutes(string? str, out ushort minutes) {
        minutes = 0;
        if (string.IsNullOrEmpty(str)) return false;

        ReadOnlySpan<char> s          = str.AsSpan();
        int                firstColon = s.IndexOf(':');
        int                lastColon  = s.LastIndexOf(':');
        if (firstColon <= 0 || lastColon <= firstColon) return false;

        if (!int.TryParse(s[..firstColon],                out int h) ||
            !int.TryParse(s[(firstColon + 1)..lastColon], out int m)) {
            return false;
        }

        int total = h * 60 + m;
        if (total is < 0 or > ushort.MaxValue) return false;

        minutes = (ushort)total;
        return true;
    }
}