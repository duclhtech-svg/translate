const documentForm = document.querySelector("#upload-form");
if (documentForm) {
    const fileInput = document.querySelector("#file");
    const status = document.querySelector("#upload-status");
    const jobs = document.querySelector("#document-jobs");
    const submit = documentForm.querySelector('button[type="submit"]');

    function setJobStatus(article, state) {
        const badge = article.querySelector("[data-job-status]");
        if (!badge) return;
        const normalized = String(state || "PENDING").toUpperCase();
        const styles = {
            COMPLETED: "status-pill status-completed",
            PROCESSING: "status-pill status-processing",
            FAILED: "status-pill status-failed",
            PENDING: "status-pill status-pending"
        };
        badge.className = styles[normalized] || styles.PENDING;
        badge.textContent = normalized.charAt(0) + normalized.slice(1).toLowerCase();
        const deleteButton = article.querySelector("[data-delete-job]");
        if (deleteButton) {
            deleteButton.disabled = normalized === "PENDING" || normalized === "PROCESSING";
        }
        let link = article.querySelector("[data-download-link]");
        if (normalized === "COMPLETED" && !link) {
            link = document.createElement("a");
            link.className = "button-secondary !px-3 !py-2";
            link.dataset.downloadLink = "";
            link.innerHTML = '<i data-lucide="download" class="h-4 w-4"></i><span>Download</span>';
            link.href = `/api/translations/${encodeURIComponent(article.dataset.jobId)}/download`;
            const actions = article.querySelector(".flex.shrink-0");
            actions?.insertBefore(link, article.querySelector("[data-delete-job]"));
            window.lucide?.createIcons();
        } else if (normalized !== "COMPLETED") {
            link?.remove();
        }
    }

    function addJob(job) {
        jobs.querySelector(".empty-state")?.remove();
        const article = document.createElement("article");
        article.className = "flex flex-col gap-3 px-5 py-4 sm:flex-row sm:items-center sm:justify-between sm:px-6";
        article.dataset.jobId = job.id;
        const details = document.createElement("div");
        details.className = "flex min-w-0 items-center gap-3";
        const icon = document.createElement("span");
        icon.className = "grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-slate-100 text-slate-500";
        icon.innerHTML = '<i data-lucide="file-text" class="h-4 w-4"></i>';
        const text = document.createElement("div");
        text.className = "min-w-0";
        const filename = document.createElement("p");
        filename.className = "truncate text-sm font-semibold text-slate-800";
        filename.textContent = job.filename;
        const languages = document.createElement("p");
        languages.className = "mt-1 text-xs text-slate-400";
        languages.textContent = `${job.sourceLanguage} → ${job.targetLanguage}`;
        text.append(filename, languages);
        details.append(icon, text);
        const actions = document.createElement("div");
        actions.className = "flex shrink-0 items-center justify-between gap-3 sm:justify-end";
        const badge = document.createElement("span");
        badge.dataset.jobStatus = "";
        actions.append(badge);
        const deleteButton = document.createElement("button");
        deleteButton.type = "button";
        deleteButton.dataset.deleteJob = "";
        deleteButton.className = "button-secondary !px-3 !py-2 text-rose-600";
        deleteButton.setAttribute("aria-label", "Delete translation from server");
        deleteButton.title = "Delete translation from server";
        deleteButton.innerHTML = '<i data-lucide="trash-2" class="h-4 w-4"></i>';
        actions.append(deleteButton);
        article.append(details, actions);
        jobs.prepend(article);
        setJobStatus(article, job.status);
        window.lucide?.createIcons();
    }

    async function refreshJobs() {
        const response = await window.apiRequest("/api/translations");
        if (!response.ok) throw new Error(await window.readProblem(response));
        const translations = await response.json();
        const current = new Map([...jobs.querySelectorAll("[data-job-id]")].map(article => [article.dataset.jobId, article]));
        translations.forEach(job => {
            const article = current.get(job.id);
            if (article) setJobStatus(article, job.status);
            else addJob(job);
        });
        return translations.some(job => job.status === "PENDING" || job.status === "PROCESSING");
    }

    jobs.addEventListener("click", async event => {
        const button = event.target.closest("[data-delete-job]");
        if (!button || button.disabled) return;
        const article = button.closest("[data-job-id]");
        if (!article || !window.confirm("Delete this translation and its files from the server? Downloaded copies on your device will not be affected.")) {
            return;
        }
        button.disabled = true;
        try {
            const response = await window.apiRequest(`/api/translations/${encodeURIComponent(article.dataset.jobId)}`, {
                method: "DELETE"
            });
            if (!response.ok) throw new Error(await window.readProblem(response));
            article.remove();
            if (!jobs.querySelector("[data-job-id]")) {
                const emptyState = document.createElement("div");
                emptyState.className = "empty-state px-6 py-14 text-center";
                const title = document.createElement("p");
                title.className = "text-sm font-semibold text-slate-700";
                title.textContent = "No documents yet";
                const description = document.createElement("p");
                description.className = "mt-1 text-sm text-slate-500";
                description.textContent = "Your translation jobs will show up here.";
                emptyState.append(title, description);
                jobs.append(emptyState);
            }
            status.textContent = "Translation and server files deleted.";
        } catch (error) {
            status.textContent = `Could not delete translation: ${error.message}`;
            button.disabled = false;
        }
    });

    documentForm.addEventListener("submit", async event => {
        event.preventDefault();
        const file = fileInput.files?.[0];
        if (!file) {
            status.textContent = "Choose a document first.";
            return;
        }
        if (file.size > 25 * 1024 * 1024) {
            status.textContent = "This file is larger than the 25 MB limit.";
            return;
        }
        const extension = file.name.split(".").pop()?.toLowerCase();
        if (!["txt", "docx", "pdf", "xlsx"].includes(extension)) {
            status.textContent = "Choose a .txt, .pdf, .docx, or .xlsx file.";
            return;
        }
        submit.disabled = true;
        submit.querySelector("span").textContent = "Uploading…";
        status.textContent = "Uploading your document…";
        try {
            const response = await window.apiRequest("/api/translations", {
                method: "POST",
                body: new FormData(documentForm)
            });
            if (!response.ok) throw new Error(await window.readProblem(response));
            const job = await response.json();
            addJob(job);
            documentForm.reset();
            document.querySelector("#selected-file")?.classList.add("hidden");
            status.textContent = "Document uploaded. Tracking its translation below.";
            let attempts = 0;
            const poll = window.setInterval(async () => {
                attempts += 1;
                try {
                    const hasPending = await refreshJobs();
                    if (!hasPending || attempts >= 60) window.clearInterval(poll);
                } catch (error) {
                    window.clearInterval(poll);
                    status.textContent = `Could not refresh job status: ${error.message}`;
                }
            }, 5000);
        } catch (error) {
            status.textContent = error.message || "Upload failed. Please try again.";
        } finally {
            submit.disabled = false;
            submit.querySelector("span").textContent = "Upload and translate";
        }
    });

    document.querySelector("#refresh-jobs")?.addEventListener("click", async event => {
        const button = event.currentTarget;
        button.disabled = true;
        try {
            await refreshJobs();
            status.textContent = "History updated.";
        } catch (error) {
            status.textContent = `Could not refresh history: ${error.message}`;
        } finally {
            button.disabled = false;
        }
    });
}
