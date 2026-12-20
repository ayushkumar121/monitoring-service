// <time-range-input>: a drop-down of recent periods, plus "Custom" for an exact start and end,
// and a button to refresh the data.
//
//   <time-range-input minutes="30"></time-range-input>        the last 30 minutes
//   <time-range-input from="..." to="..."></time-range-input>  fixed times, in epoch milliseconds
//
// Optional: max-days (default 90) limits the length of a custom range.
//
// When the range changes, or on refresh, it fires a bubbling "range-change" event with event.detail set to
// {minutes} or {from, to}. Unless a listener calls preventDefault(), the page then reloads
// with the new range in its URL.
(() => {
    const PRESETS = [
        [15, 'Last 15 minutes'], [30, 'Last 30 minutes'], [60, 'Last hour'], [360, 'Last 6 hours'],
        [1440, 'Last 24 hours'], [10080, 'Last 7 days'], [43200, 'Last 30 days']
    ];

    class TimeRangeInput extends HTMLElement {

        connectedCallback() {
            if (this.childElementCount) {
                return; // Moved within the page.
            }
            this.innerHTML = `
                <label>Time range <select></select></label>
                <button type="button" class="refresh icon-button" aria-label="Refresh" title="Refresh">
                    <svg viewBox="0 0 24 24" aria-hidden="true">
                        <path d="M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8"/>
                        <path d="M21 3v5h-5"/>
                        <path d="M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16"/>
                        <path d="M8 16H3v5"/>
                    </svg>
                </button>
                <form class="custom-range" hidden>
                    <label>From <input type="datetime-local" name="from" required></label>
                    <label>To <input type="datetime-local" name="to" required></label>
                    <button type="submit">Apply</button>
                </form>`;
            this.select = this.querySelector('select');
            this.form = this.querySelector('form');

            const {minutes, from, to} = this.value;
            const presets = [...PRESETS];
            if (minutes && !presets.some(([value]) => value === minutes)) {
                presets.unshift([minutes, `Last ${minutes} minutes`]);
            }
            presets.forEach(([value, label]) => this.select.add(new Option(label, value)));
            this.select.add(new Option('Custom', 'custom'));
            this.select.value = minutes ?? 'custom';
            this.showCustom(from, to);

            this.select.addEventListener('change', () => this.onSelect());
            this.querySelector('.refresh').addEventListener('click', () => this.change(this.value));
            this.form.addEventListener('submit', event => this.onSubmit(event));
            this.form.addEventListener('input', () => this.form.elements.to.setCustomValidity(''));
        }

        /** {minutes} or {from, to}. */
        get value() {
            return this.hasAttribute('from')
                ? {from: Number(this.getAttribute('from')), to: Number(this.getAttribute('to'))}
                : {minutes: Number(this.getAttribute('minutes') || 30)};
        }

        showCustom(from, to) {
            const custom = this.select.value === 'custom';
            this.form.hidden = !custom;
            if (custom) {
                this.form.elements.from.value = toLocalInput(from);
                this.form.elements.to.value = toLocalInput(to);
            }
        }

        onSelect() {
            if (this.select.value === 'custom') {
                // Start from the period shown now, so only small changes are needed.
                const {minutes, from = Date.now() - minutes * 60_000, to = Date.now()} = this.value;
                this.showCustom(from, to);
                this.form.elements.from.focus();
            } else {
                this.showCustom();
                this.change({minutes: Number(this.select.value)});
            }
        }

        onSubmit(event) {
            event.preventDefault();
            const fromInput = this.form.elements.from, toInput = this.form.elements.to;
            const from = new Date(fromInput.value).getTime(), to = new Date(toInput.value).getTime();
            const maxDays = Number(this.getAttribute('max-days') || 90);
            if (to <= from) {
                toInput.setCustomValidity('The end must be after the start.');
            } else if (to - from > maxDays * 86_400_000) {
                toInput.setCustomValidity(`Choose at most ${maxDays} days.`);
            }
            if (this.form.reportValidity()) {
                this.change({from, to});
            }
        }

        change(range) {
            ['minutes', 'from', 'to'].forEach(name =>
                range[name] === undefined ? this.removeAttribute(name) : this.setAttribute(name, range[name]));
            const event = new CustomEvent('range-change', {detail: range, bubbles: true, cancelable: true});
            if (this.dispatchEvent(event)) {
                location.href = TimeRangeInput.applyTo(location.href, range);
            }
        }

        /** Returns the URL with its range replaced, on the first page if it has pages. */
        static applyTo(href, range) {
            const url = new URL(href, location.href);
            ['minutes', 'from', 'to', 'before'].forEach(name => url.searchParams.delete(name));
            Object.entries(range).forEach(([name, value]) => url.searchParams.set(name, value));
            return url.href;
        }
    }

    /** Formats for a datetime-local input, which has no time zone and uses the browser's local time. */
    function toLocalInput(ms) {
        const date = new Date(ms);
        return new Date(ms - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
    }

    customElements.define('time-range-input', TimeRangeInput);
    window.TimeRangeInput = TimeRangeInput;
})();
