/*
 * Formatos de fecha/hora es-PE y límites del día local. Reúne lo que en Kotlin
 * vive en StoreApp.kt (DateTimeFormatter), StoreViewModel.kt (dayBoundsAt) y
 * DailySalesShareText.kt (ShareDateFormatter) para no duplicarlo entre el
 * proceso principal y el renderer. Módulo UMD (window.EscanerDates / require).
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.EscanerDates = factory();
  }
}(typeof self !== 'undefined' ? self : globalThis, function () {
  'use strict';

  // Se extraen las partes por separado porque los patrones Java ("EEEE d 'de' MMMM")
  // no llevan la coma que Intl pone tras el día de la semana.
  const datePartsFormatter = new Intl.DateTimeFormat('es-PE', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  });
  const timePartsFormatter = new Intl.DateTimeFormat('es-PE', {
    hour: 'numeric',
    minute: '2-digit',
    hour12: true,
  });

  function capitalizeFirst(text) {
    return text.length === 0 ? text : text.charAt(0).toUpperCase() + text.slice(1);
  }

  /** Convierte "yyyy-MM-dd" a Date local (mediodía, lejos de los bordes del día). */
  function parseLocalDate(dateString) {
    const [year, month, day] = dateString.split('-').map(Number);
    return new Date(year, month - 1, day, 12);
  }

  function partsByType(formatter, date) {
    const parts = {};
    for (const part of formatter.formatToParts(date)) parts[part.type] = part.value;
    return parts;
  }

  /** "EEEE d 'de' MMMM" es-PE con la primera letra en mayúscula (tarjeta resumen). */
  function formatDailyDate(dateString) {
    const parts = partsByType(datePartsFormatter, parseLocalDate(dateString));
    return capitalizeFirst(`${parts.weekday} ${parts.day} de ${parts.month}`);
  }

  /** "EEEE d 'de' MMMM 'de' yyyy" es-PE con la primera letra en mayúscula (PDF). */
  function formatShareDate(dateString) {
    const parts = partsByType(datePartsFormatter, parseLocalDate(dateString));
    return capitalizeFirst(
      `${parts.weekday} ${parts.day} de ${parts.month} de ${parts.year}`,
    );
  }

  /** "h:mm a" es-PE (por ejemplo "3:45 p. m."). */
  function formatSaleTime(epochMillis) {
    const parts = partsByType(timePartsFormatter, new Date(epochMillis));
    return `${parts.hour}:${parts.minute} ${parts.dayPeriod}`;
  }

  /** LocalDate.toString(): "yyyy-MM-dd" en la zona local. */
  function localDateString(date) {
    const year = String(date.getFullYear()).padStart(4, '0');
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  }

  /**
   * Puerto de dayBoundsAt (StoreViewModel.kt): límites [inicio, fin) en milis
   * del día local que contiene instantMillis, más su fecha "yyyy-MM-dd".
   */
  function dayBoundsAt(instantMillis) {
    const instant = new Date(instantMillis);
    const start = new Date(instant.getFullYear(), instant.getMonth(), instant.getDate());
    const end = new Date(instant.getFullYear(), instant.getMonth(), instant.getDate() + 1);
    return {
      date: localDateString(start),
      startInclusive: start.getTime(),
      endExclusive: end.getTime(),
    };
  }

  return {
    formatDailyDate,
    formatShareDate,
    formatSaleTime,
    localDateString,
    dayBoundsAt,
  };
}));
