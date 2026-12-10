const translationForm = document.querySelector("#text-translation-form");
if (translationForm) {
    const source = document.querySelector("#sourceText");
    const sourceLanguage = document.querySelector("#sourceLanguage");
    const targetLanguage = document.querySelector("#targetLanguage");
    const counter = document.querySelector("#character-count");
    const output = document.querySelector("#translated-text");
    const status = document.querySelector("#translation-status");
    const submit = document.querySelector("#translate-button");
    const copy = document.querySelector("#copy-translation");

    source.addEventListener("input", () => {
        counter.textContent = `${source.value.length} / 5000`;
    });
    document.querySelector("#clear-text").addEventListener("click", () => {
        source.value = "";
        source.dispatchEvent(new Event("input"));
        source.focus();
        output.textContent = "Your translation will appear here.";
        output.classList.add("is-placeholder");
        copy.disabled = true;
        status.textContent = "";
    });
    document.querySelector("#paste-text").addEventListener("click", async () => {
        try {
            source.value = await navigator.clipboard.readText();
            source.dispatchEvent(new Event("input"));
            source.focus();
            status.textContent = "Text pasted.";
        } catch {
            status.textContent = "Clipboard access is unavailable. Paste using your keyboard instead.";
        }
    });
    document.querySelector("#swap-languages").addEventListener("click", () => {
        const previousSource = sourceLanguage.value;
        if (previousSource === "auto") {
            status.textContent = "Select a source language before swapping.";
            return;
        }
        sourceLanguage.value = targetLanguage.value;
        targetLanguage.value = previousSource;
    });
    copy.addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText(output.textContent);
            window.showToast("Translation copied");
        } catch {
            status.textContent = "Could not access the clipboard. Select and copy the translation instead.";
        }
    });
    translationForm.addEventListener("submit", async event => {
        event.preventDefault();
        if (!source.value.trim()) {
            source.focus();
            status.textContent = "Enter text to translate.";
            return;
        }
        submit.disabled = true;
        submit.querySelector("span").textContent = "Translating…";
        status.textContent = "Translating…";
        try {
            const response = await window.apiRequest("/api/text-translations", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    text: source.value,
                    sourceLanguage: sourceLanguage.value,
                    targetLanguage: targetLanguage.value
                })
            });
            if (!response.ok) throw new Error(await window.readProblem(response));
            const result = await response.json();
            output.textContent = result.translatedText;
            output.classList.remove("is-placeholder");
            copy.disabled = false;
            status.textContent = "Translation complete.";
        } catch (error) {
            status.textContent = error.message || "Translation failed. Please try again.";
        } finally {
            submit.disabled = false;
            submit.querySelector("span").textContent = "Translate";
        }
    });
}
