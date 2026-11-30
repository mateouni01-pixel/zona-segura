'use strict';
(() => {
    const seed = document.getElementById('datos-mapa-patrulla');
    if (!seed) return;
    const map = L.map('mapa-patrulla').setView([-17.7833, -63.1821], 13);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '&copy; OpenStreetMap contributors' }).addTo(map);
    const markers = new Map();
    for (const order of JSON.parse(seed.textContent)) {
        if (!Number.isFinite(order.latitud) || !Number.isFinite(order.longitud)) continue;
        const label = document.createElement('a');
        label.href = '#orden-' + order.id;
        label.textContent = 'Orden #' + order.id + ' · ' + order.recurso;
        markers.set(String(order.id), L.marker([order.latitud, order.longitud]).addTo(map).bindPopup(label));
    }
    if (markers.size) map.fitBounds(L.featureGroup([...markers.values()]).getBounds().pad(.2), { maxZoom: 16 });
    document.querySelectorAll('[data-ubicar-orden]').forEach(button => button.addEventListener('click', () => {
        const marker = markers.get(button.dataset.ubicarOrden);
        if (!marker) return;
        document.getElementById('mapa-patrulla').scrollIntoView({ behavior: 'smooth', block: 'center' });
        map.setView(marker.getLatLng(), 16);
        marker.openPopup();
    }));
})();
