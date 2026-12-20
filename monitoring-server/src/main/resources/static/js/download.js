// Saves data that the server puts on the page as a CSV file.
//
//   <section data-rows='[{"route": ..., "requests": ...}, ...]' data-name="demo endpoints">
//       <button type="button" data-download>Download data</button>
//   </section>
//
// Also works with data-points, which charts use. Columns are named after the fields.
(() => {
    function cell(value) {
        if (typeof value !== 'string') {
            return value ?? '';
        }
        // A leading quote stops spreadsheets from running text such as "=1+1" as a formula.
        const text = /^[=+\-@\t\r]/.test(value) ? `'${value}` : value;
        return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
    }

    /** Puts the start time of chart points in a readable "time" column. */
    function withTime({startMs, ...rest}) {
        return startMs === undefined ? rest : {time: new Date(startMs).toISOString(), ...rest};
    }

    function download(group) {
        const rows = JSON.parse(group.dataset.rows ?? group.dataset.points).map(withTime);
        const columns = Object.keys(rows[0] ?? {});
        const csv = [columns, ...rows.map(row => columns.map(name => cell(row[name])))]
            .map(cells => cells.join(',')).join('\r\n') + '\r\n';

        const link = document.createElement('a');
        link.href = URL.createObjectURL(new Blob([csv], {type: 'text/csv'}));
        link.download = `${group.dataset.name.replace(/[^\p{L}\p{N}]+/gu, '-').slice(0, 80)}.csv`;
        link.click();
        URL.revokeObjectURL(link.href);
    }

    document.addEventListener('click', event => {
        const button = event.target.closest('[data-download]');
        if (button) {
            download(button.closest('[data-rows], [data-points]'));
        }
    });
})();
