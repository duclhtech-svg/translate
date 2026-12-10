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
