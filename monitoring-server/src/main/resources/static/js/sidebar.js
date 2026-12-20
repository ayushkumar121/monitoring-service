// Collapses the sidebar to icons, and remembers it in this browser.
// Loaded in the head without "defer", so that the page never flashes in the wrong width.
(() => {
    const KEY = 'sidebar-collapsed';
    const root = document.documentElement;

    // Storage can be turned off in the browser. The button still works then, but only on this page.
    function load() {
        try {
            return localStorage.getItem(KEY) === 'true';
        } catch {
            return false;
        }
    }

    function save(collapsed) {
        try {
            localStorage.setItem(KEY, String(collapsed));
        } catch {
            // See load().
        }
    }

    function update(collapsed) {
        root.classList.toggle('sidebar-collapsed', collapsed);
        const button = document.getElementById('sidebar-toggle');
        if (button) {
            button.setAttribute('aria-expanded', String(!collapsed));
            button.title = collapsed ? 'Expand sidebar' : 'Collapse sidebar';
        }
    }

    update(load());
    document.addEventListener('DOMContentLoaded', () => {
        update(load());
        document.getElementById('sidebar-toggle')?.addEventListener('click', () => {
            const collapsed = !root.classList.contains('sidebar-collapsed');
            save(collapsed);
            update(collapsed);
        });
    });
})();
