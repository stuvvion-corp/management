package org.stuvvion.management.payments.adapter.output.nuvei

import java.security.MessageDigest

object NuveiChecksums {
    /**
     * Checksum del DMN (verificado en la documentación de Nuvei): hash(secreto + totalAmount + currency + responseTimeStamp +
     * ppp_TransactionID + Status + productId), reemplazando "+" por espacio en los valores. Claves sin distinguir mayúsculas.
     */
    fun dmn(secret: String, p: Map<String, String>, hash: NuveiHash): String {
        fun v(name: String) = (p[name.lowercase()] ?: "").replace('+', ' ')
        return hash.hex(secret + v("totalAmount") + v("currency") + v("responseTimeStamp") + v("ppp_TransactionID") + v("Status") + v("productId"))
    }

    /**
     * Checksum de la SOLICITUD a la página de pago. [VERIFICAR] — la documentación consultada no lo publica; se implementa el orden
     * clásico: secreto + merchant_id + currency + total_amount + (item_name_1 + item_amount_1 + item_quantity_1) + time_stamp.
     * Si el sandbox lo rechaza, ajustar aquí (p. ej. sin item_name) mediante management.payments.nuvei.checksum-include-item-names.
     */
    fun request(
        secret: String, merchantId: String, currency: String, totalAmount: String,
        itemName: String, itemAmount: String, itemQuantity: String, timeStamp: String, includeItemName: Boolean, hash: NuveiHash,
    ): String = hash.hex(
        secret + merchantId + currency + totalAmount + (if (includeItemName) itemName else "") + itemAmount + itemQuantity + timeStamp,
    )

    fun constantTimeEquals(a: String, b: String): Boolean = MessageDigest.isEqual(a.lowercase().toByteArray(Charsets.US_ASCII), b.lowercase().toByteArray(Charsets.US_ASCII))
}
