'use strict';
(() => {
    const form = document.getElementById('crear-reporte-ciudadano');
    if (!form) return;
    const type = form.elements.TipoIncidenteId;
    const otherGroup = document.getElementById('otro-tipo-incidente');
    const other = form.elements.OtroTipoIncidente;
    const updateOther = () => {
        const selected = type.selectedOptions[0]?.dataset.otros === 'true';
        otherGroup.hidden = !selected;
        other.disabled = !selected;
        other.required = selected;
        form.elements.Descripcion.maxLength = selected ? 2000 - ('Otros: ' + other.value.trim() + '\n\n').length : 2000;
    };
    type.addEventListener('change', updateOther);
    other.addEventListener('input', updateOther);
    updateOther();
    const button = document.getElementById('obtener-ubicacion');
    const status = document.getElementById('ubicacion-estado');
    let captured = 0;
    button.addEventListener('click', () => {
        captured = 0; form.elements.Latitud.value = ''; form.elements.Longitud.value = '';
        if (!navigator.geolocation) { status.textContent = 'Este navegador no ofrece ubicación. Usa un navegador con permiso de ubicación.'; return; }
        button.disabled = true; status.textContent = 'Obteniendo tu ubicación…';
        navigator.geolocation.getCurrentPosition(position => {
            button.disabled = false;
            if (!Number.isFinite(position.coords.accuracy) || position.coords.accuracy > 100 || Date.now() - position.timestamp > 120000) {
                status.textContent = 'La lectura no es suficientemente precisa o reciente. Acércate a una zona abierta y vuelve a intentar.'; return;
            }
            captured = position.timestamp;
            form.elements.Latitud.value = position.coords.latitude.toFixed(6);
            form.elements.Longitud.value = position.coords.longitude.toFixed(6);
            status.textContent = 'Ubicación obtenida. Precisión aproximada: ' + Math.round(position.coords.accuracy) + ' metros.';
        }, () => {
            button.disabled = false; status.textContent = 'No se pudo obtener la ubicación. Revisa el permiso del navegador y vuelve a intentar.';
        }, { enableHighAccuracy: true, maximumAge: 30000, timeout: 45000 });
    });
    form.addEventListener('submit', event => {
        if (!captured || Date.now() - captured > 120000) { event.preventDefault(); status.textContent = 'Obtén una ubicación reciente antes de registrar el reporte.'; button.focus(); }
    });
})();
