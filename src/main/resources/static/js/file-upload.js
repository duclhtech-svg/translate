const uploadInput = document.querySelector("#file");
const dropZone = document.querySelector("#drop-zone");
const selectedFile = document.querySelector("#selected-file");

function showSelectedFile(file) {
    if (!selectedFile || !file) return;
    selectedFile.replaceChildren();
    const icon = document.createElement("i");
    icon.dataset.lucide = "file-check-2";
    icon.className = "h-4 w-4 text-indigo-600";
    const description = document.createElement("span");
    description.textContent = `${file.name} · ${(file.size / (1024 * 1024)).toFixed(2)} MB`;
    selectedFile.append(icon, description);
    selectedFile.classList.add("flex");
    selectedFile.classList.remove("hidden");
    window.lucide?.createIcons();
}

uploadInput?.addEventListener("change", () => showSelectedFile(uploadInput.files?.[0]));
dropZone?.addEventListener("dragover", event => {
    event.preventDefault();
    dropZone.classList.add("is-dragging");
});
dropZone?.addEventListener("dragleave", event => {
    if (!dropZone.contains(event.relatedTarget)) dropZone.classList.remove("is-dragging");
});
dropZone?.addEventListener("drop", event => {
    event.preventDefault();
    dropZone.classList.remove("is-dragging");
    const [file] = event.dataTransfer.files;
    if (!file || !uploadInput) return;
    const transfer = new DataTransfer();
    transfer.items.add(file);
    uploadInput.files = transfer.files;
    uploadInput.dispatchEvent(new Event("change", { bubbles: true }));
});
