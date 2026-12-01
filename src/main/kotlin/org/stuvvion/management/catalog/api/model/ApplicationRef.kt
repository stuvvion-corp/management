package org.stuvvion.management.catalog.api.model

/** Aplicación activa del ecosistema (StuvGraph, StuvCommerce…). Cada una se contrata y se factura por separado. */
data class ApplicationRef(val appKey: String, val name: String, val kind: String)
