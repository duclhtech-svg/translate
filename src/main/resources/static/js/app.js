window.apiRequest = async function (url, options = {}) {
    const csrfToken = document.querySelector('meta[name="_csrf"]')?.content;
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.content;
    const headers = new Headers(options.headers || {});
    if (csrfToken && csrfHeader) headers.set(csrfHeader, csrfToken);
    return fetch(url, { ...options, headers, credentials: "same-origin" });
};

window.readProblem = async function (response) {
    try {
        const body = await response.json();
        return body.detail || body.message || `Request failed (${response.status})`;
    } catch {
        return `Request failed (${response.status})`;
    }
};

window.showToast = function (message) {
    const toast = document.createElement("div");
    toast.className = "toast-message";
    toast.setAttribute("role", "status");
    toast.textContent = message;
    document.body.append(toast);
    window.setTimeout(() => toast.remove(), 2200);
};

document.addEventListener("DOMContentLoaded", () => {
    window.lucide?.createIcons();
    const toggle = document.querySelector("#mobile-nav-toggle");
    const navigation = document.querySelector("#mobile-nav");
    toggle?.addEventListener("click", () => {
        const expanded = toggle.getAttribute("aria-expanded") === "true";
        toggle.setAttribute("aria-expanded", String(!expanded));
        navigation?.classList.toggle("hidden", expanded);
        toggle.innerHTML = expanded
            ? '<i data-lucide="menu" class="h-5 w-5"></i>'
            : '<i data-lucide="x" class="h-5 w-5"></i>';
        window.lucide?.createIcons();
    });
});
