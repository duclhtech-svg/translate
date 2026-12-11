export function collectSpeechInterim(previousSegments, results, startIndex) {
    const segments = previousSegments.slice(0, startIndex);
    for (let index = startIndex; index < results.length; index++) {
        const result = results[index];
        segments[index] = result.isFinal ? "" : result[0]?.transcript?.trim() || "";
    }
    segments.length = results.length;
    return { segments, text: segments.filter(Boolean).join(" ") };
}

export function addTerminalPunctuation(text, language, kind) {
    const trimmed = text.trimEnd();
    if (!trimmed) return trimmed;

    const punctuation = /^(ja|zh)(-|$)/i.test(language) ? { comma: "、", period: "。" } : { comma: ",", period: "." };
    if (kind === "comma") {
        return /[,，、.!?。！？;；:：]$/.test(trimmed) ? trimmed : `${trimmed}${punctuation.comma}`;
    }
    if (/[.!?。！？]$/.test(trimmed)) return trimmed;
    if (/[,，、;；:：]$/.test(trimmed)) return `${trimmed.slice(0, -1)}${punctuation.period}`;
    return `${trimmed}${punctuation.period}`;
}

export function normalizeAfterCommas(text, language) {
    const locale = language.replaceAll("_", "-");
    return text.replace(/([,，]\s*)(\p{Lu})/gu, (_, separator, letter) =>
        `${separator}${letter.toLocaleLowerCase(locale)}`);
}

export function getCumulativeSpeechRemainder(text, sentLength) {
    const cumulative = text.trimStart();
    const start = Math.min(Math.max(sentLength, 0), cumulative.length);
    const remainder = cumulative.slice(start);
    const leadingWhitespace = remainder.length - remainder.trimStart().length;
    return {
        cumulative,
        sentLength: start + leadingWhitespace,
        pendingText: remainder.trimStart()
    };
}

export function splitSpeechChunk(text, maxLength = 500, targetTokens = 35, maxTokens = 60, minTokens = 20) {
    const tokens = [...text.matchAll(/\S+/g)];
    const minTokensReached = tokens.length >= minTokens;
    const maxReached = tokens.length >= maxTokens;
    const charLimitReached = text.length > maxLength;
    if (!minTokensReached && !charLimitReached) return null;

    let tokenCut = text.length;
    if (minTokensReached) {
        const maxPosition = tokens[maxTokens]?.index ?? text.length;
        const targetPosition = tokens[targetTokens]?.index ?? text.length;
        const punctuation = [...text.slice(0, maxPosition).matchAll(/[,.，。!?！？;；]/g)];
        if (punctuation.length) {
            tokenCut = punctuation.reduce((nearest, match) =>
                Math.abs(match.index - targetPosition) < Math.abs(nearest.index - targetPosition) ? match : nearest
            ).index + 1;
        } else if (maxReached) {
            tokenCut = maxPosition;
        } else if (!charLimitReached) {
            return null;
        }
    }

    let charCut = text.length;
    if (charLimitReached) {
        const punctuation = [...text.slice(0, maxLength + 100).matchAll(/[,.，。!?！？;；]/g)]
            .map(match => match.index + 1);
        const nearbyPunctuation = punctuation.filter(position => position >= maxLength * 0.5);
        charCut = nearbyPunctuation.length
            ? nearbyPunctuation.reduce((nearest, position) =>
                Math.abs(position - maxLength) < Math.abs(nearest - maxLength) ? position : nearest)
            : punctuation.at(-1);

        if (!charCut) {
            const wordBoundary = text.lastIndexOf(" ", maxLength);
            charCut = wordBoundary > 0 ? wordBoundary : maxLength;
        }
    }

    const cut = Math.min(charCut, tokenCut);
    const chunk = text.slice(0, cut).trim();
    const remainder = text.slice(cut).trimStart();
    const consumed = text.length - remainder.length;
    return chunk
        ? { chunk, remainder, consumed }
        : {
            chunk: text.slice(0, maxLength).trim(),
            remainder: text.slice(maxLength).trimStart(),
            consumed: text.length - text.slice(maxLength).trimStart().length
        };
}
