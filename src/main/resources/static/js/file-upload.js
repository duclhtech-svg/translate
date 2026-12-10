const uploadForm = document.querySelector("#upload-form");
uploadForm?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const status = document.querySelector("#upload-status");
    const button = uploadForm.querySelector("button[type=submit]");
    button.disabled = true;
    status.textContent = "Uploading...";
    try {
        const response = await window.apiRequest("/api/translations", {
            method: "POST",
            body: new FormData(uploadForm)
        });
        if (!response.ok) throw new Error(await window.readProblem(response));
        const job = await response.json();
        status.textContent = `Job ${job.id} accepted. Refresh the page to see its status.`;
        uploadForm.reset();
    } catch (error) {
        status.textContent = error.message;
    } finally {
        button.disabled = false;
    }
});
