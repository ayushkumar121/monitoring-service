// Draws line charts from data that the server puts on the page.
//
//   <section data-points='[{"startMs": ..., "avgMs": ...}, ...]' data-name="demo">
//       <canvas data-series="avgMs:Average, p95Ms:p95" data-unit=" ms"></canvas>
//   </section>
//
// Each point has a startMs and any other values. A canvas picks which of them to show, and may set
// data-max (the smallest top of the scale), data-color, and data-sparkline for a small line without axes. See download.js for saving the points as a file.
(() => {
    const COLORS = ['#257de0', '#f47230'];
    const AXIS_WIDTH = 72;
    Chart.defaults.font.family = getComputedStyle(document.body).fontFamily;
    let charts = [];

    // A vertical line at the hovered time.
    const crosshair = {
        id: 'crosshair',
        afterDatasetsDraw(chart) {
            const active = chart.tooltip?.getActiveElements();
            if (!active?.length) {
                return;
            }
            const {ctx, chartArea: {top, bottom}} = chart;
            const x = active[0].element.x;
            ctx.save();
            ctx.strokeStyle = '#bbb';
            ctx.beginPath();
            ctx.moveTo(x, top);
            ctx.lineTo(x, bottom);
            ctx.stroke();
            ctx.restore();
        }
    };

    function format(value) {
        return value.toLocaleString(undefined, {maximumFractionDigits: 1});
    }

    function timeFormat(points) {
        const span = points.at(-1).startMs - points[0].startMs;
        const time = {hour: '2-digit', minute: '2-digit'};
        const date = {day: 'numeric', month: 'short'};
        return new Intl.DateTimeFormat(undefined,
            span > 7 * 86_400_000 ? date : span > 20 * 3_600_000 ? {...date, ...time} : time);
    }

    function line(label, color, data) {
        return {
            label, data, borderColor: color, backgroundColor: color, borderWidth: 2,
            spanGaps: true, // Joins points across times without data, such as latency with no requests.
            // A single value can't make a line, so show it as a dot.
            pointRadius: data.filter(value => value != null).length === 1 ? 3 : 0,
            pointHoverRadius: 4
        };
    }

    function draw(canvas, points, labels) {
        const {series, unit = '', max, color, sparkline} = canvas.dataset;
        const small = sparkline !== undefined;
        const datasets = series.split(',').map((entry, i) => {
            const [key, label] = entry.split(':').map(part => part.trim());
            return line(label, color || COLORS[i], points.map(point => point[key]));
        });

        charts.push(new Chart(canvas, {
            type: 'line',
            data: {labels, datasets},
            plugins: [crosshair],
            options: {
                animation: false,
                maintainAspectRatio: false,
                layout: {padding: small ? 3 : 0}, // Keeps the line and its dots from being cut off.
                interaction: {mode: 'index', intersect: false},
                plugins: {
                    legend: {
                        display: !small && datasets.length > 1, align: 'start',
                        labels: {usePointStyle: true, pointStyle: 'line', color: '#666'}
                    },
                    tooltip: {
                        usePointStyle: true,
                        displayColors: !small, padding: small ? 4 : 6, titleMarginBottom: small ? 2 : 6,
                        callbacks: {
                            labelPointStyle: () => ({pointStyle: 'line', rotation: 0}),
                            label: item => ` ${format(item.parsed.y)}${unit}  ${item.dataset.label}`
                        }
                    }
                },
                scales: {
                    x: {display: !small, grid: {display: false}, ticks: {
                        color: '#777', maxRotation: 0, autoSkipPadding: 16,
                        maxTicksLimit: labels[0].length > 10 ? 3 : 6 // Labels with a date and time are long.
                    }},
                    y: {
                        display: !small,
                        beginAtZero: true, suggestedMax: max ? Number(max) : undefined,
                        afterFit: axis => axis.width = small ? 0 : AXIS_WIDTH, // Lines up the time axes of all charts.
                        border: {display: false}, grid: {color: '#eee'},
                        ticks: {color: '#777', maxTicksLimit: 5, callback: value => format(value) + unit}
                    }
                }
            }
        }));
    }

    function render(root) {
        // Charts of a previous side panel are no longer on the page.
        charts = charts.filter(chart => chart.canvas?.isConnected || chart.destroy());

        root.querySelectorAll('[data-points]').forEach(group => {
            const points = JSON.parse(group.dataset.points);
            const labels = points.map(point => timeFormat(points).format(point.startMs));
            group.querySelectorAll('canvas[data-series]').forEach(canvas => draw(canvas, points, labels));
        });
    }

    document.addEventListener('panel:loaded', event => render(event.target));
    render(document);
})();
