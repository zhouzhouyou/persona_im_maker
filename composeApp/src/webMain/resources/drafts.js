// Commit each PIM or PIML in a single transaction, including its binary images.
window.personaDraft = (key, file) => new Promise((resolve, reject) => {
    const open = indexedDB.open("persona-im-maker", 1);
    open.onupgradeneeded = () => open.result.createObjectStore("projects");
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
        const db = open.result;
        try {
            const tx = db.transaction("projects", file ? "readwrite" : "readonly");
            const store = tx.objectStore("projects");
            const request = file ? store.put(file, key) : store.get(key);
            tx.oncomplete = () => resolve(file ? null : request.result ?? null);
            tx.onabort = () => reject(tx.error);
        } catch (error) {
            reject(error);
        } finally {
            db.close();
        }
    };
});
