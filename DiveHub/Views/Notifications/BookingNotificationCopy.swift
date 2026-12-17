import Foundation

/// Inbox rows store the English template written by the server.
/// Known booking templates are shown in the in-app language. Custom admin pushes stay as written.
enum BookingNotificationCopy {
    static func display(title: String, message: String, language: AppLanguage) -> (String, String) {
        let key = message.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let pack = byBody[key] else { return (title, message) }
        return pack[language.rawValue] ?? pack["en"] ?? (title, message)
    }

    private static let byBody: [String: [String: (String, String)]] = [
        "Your dive booking has a new quote. Open the app to review.": pack(
            ("Booking quote ready", "Your dive booking has a new quote. Open the app to review."),
            ("Предложение по брони готово", "По вашей брони появилась новая цена. Откройте приложение, чтобы посмотреть."),
            ("Presupuesto de la reserva listo", "Tu reserva de buceo tiene un presupuesto nuevo. Ábrelo en la app."),
            ("Angebot zur Buchung bereit", "Für deine Tauchbuchung liegt ein neues Angebot vor. Öffne die App."),
            ("Devis de réservation prêt", "Votre réservation a un nouveau devis. Ouvrez l’application pour le voir."),
            ("预订报价已就绪", "您的潜水预订有了新报价。请打开应用查看。"),
            ("عرض سعر الحجز جاهز", "لحجز الغوص عرض سعر جديد. افتح التطبيق للمراجعة.")
        ),
        "Your dive booking is confirmed. See you underwater!": pack(
            ("Booking confirmed", "Your dive booking is confirmed. See you underwater!"),
            ("Бронь подтверждена", "Ваша бронь подтверждена. До встречи под водой!"),
            ("Reserva confirmada", "Tu reserva de buceo está confirmada. ¡Nos vemos bajo el agua!"),
            ("Buchung bestätigt", "Deine Tauchbuchung ist bestätigt. Bis unter Wasser!"),
            ("Réservation confirmée", "Votre réservation est confirmée. À bientôt sous l’eau !"),
            ("预订已确认", "您的潜水预订已确认。水下见！"),
            ("تم تأكيد الحجز", "تم تأكيد حجز الغوص. نراك تحت الماء!")
        ),
        "Your dive booking was marked completed. Thanks for diving with us.": pack(
            ("Booking completed", "Your dive booking was marked completed. Thanks for diving with us."),
            ("Погружение завершено", "Бронь отмечена как завершённая. Спасибо, что ныряли с нами."),
            ("Reserva completada", "Tu reserva se marcó como completada. Gracias por bucear con nosotros."),
            ("Buchung abgeschlossen", "Deine Tauchbuchung wurde abgeschlossen. Danke fürs Tauchen mit uns."),
            ("Réservation terminée", "Votre réservation est marquée comme terminée. Merci d’avoir plongé avec nous."),
            ("预订已完成", "您的潜水预订已标记为完成。感谢与我们一起潜水。"),
            ("اكتمل الحجز", "تم تعليم حجز الغوص كمكتمل. شكراً لغوصك معنا.")
        ),
        "Your dive booking was cancelled. Check the app for details.": pack(
            ("Booking cancelled", "Your dive booking was cancelled. Check the app for details."),
            ("Бронь отменена", "Ваша бронь отменена. Подробности в приложении."),
            ("Reserva cancelada", "Tu reserva de buceo fue cancelada. Revisa los detalles en la app."),
            ("Buchung storniert", "Deine Tauchbuchung wurde storniert. Details findest du in der App."),
            ("Réservation annulée", "Votre réservation a été annulée. Consultez l’application pour les détails."),
            ("预订已取消", "您的潜水预订已取消。请在应用中查看详情。"),
            ("أُلغي الحجز", "أُلغي حجز الغوص. راجع التفاصيل في التطبيق.")
        ),
        "Your dive booking payment was refunded. Check the app for details.": pack(
            ("Booking refunded", "Your dive booking payment was refunded. Check the app for details."),
            ("Возврат по брони", "Оплата брони возвращена. Подробности в приложении."),
            ("Reserva reembolsada", "Se reembolsó el pago de tu reserva. Revisa la app."),
            ("Buchung erstattet", "Die Zahlung deiner Tauchbuchung wurde erstattet. Details in der App."),
            ("Réservation remboursée", "Le paiement de votre réservation a été remboursé. Consultez l’application."),
            ("预订已退款", "您的潜水预订款项已退回。请在应用中查看详情。"),
            ("تم رد مبلغ الحجز", "أُعيد مبلغ حجز الغوص. راجع التفاصيل في التطبيق.")
        ),
        "Your dive booking payment was received. Open the app for details.": pack(
            ("Payment received", "Your dive booking payment was received. Open the app for details."),
            ("Оплата получена", "Оплата брони получена. Подробности в приложении."),
            ("Pago recibido", "Recibimos el pago de tu reserva. Ábrela en la app."),
            ("Zahlung eingegangen", "Die Zahlung für deine Tauchbuchung ist eingegangen. Details in der App."),
            ("Paiement reçu", "Le paiement de votre réservation a été reçu. Ouvrez l’application."),
            ("已收到付款", "已收到您的潜水预订付款。请打开应用查看详情。"),
            ("تم استلام الدفع", "استلمنا دفعة حجز الغوص. افتح التطبيق للتفاصيل.")
        ),
        "Your dive booking is about 24 hours away. Check the app for details.": pack(
            ("Dive tomorrow", "Your dive booking is about 24 hours away. Check the app for details."),
            ("Погружение завтра", "До брони около суток. Подробности в приложении."),
            ("Buceo mañana", "Tu reserva es dentro de unas 24 horas. Revisa la app."),
            ("Tauchgang morgen", "Deine Buchung ist in etwa 24 Stunden. Details in der App."),
            ("Plongée demain", "Votre réservation est dans environ 24 heures. Consultez l’application."),
            ("明天潜水", "距离您的预订大约还有 24 小时。请在应用中查看详情。"),
            ("الغوص غداً", "حجزك بعد نحو 24 ساعة. راجع التفاصيل في التطبيق.")
        ),
        "Your dive booking is today. Open the app for time and details.": pack(
            ("Dive today", "Your dive booking is today. Open the app for time and details."),
            ("Погружение сегодня", "Ваша бронь на сегодня. Время и подробности в приложении."),
            ("Buceo hoy", "Tu reserva es hoy. Abre la app para la hora y los detalles."),
            ("Tauchgang heute", "Deine Buchung ist heute. Uhrzeit und Details in der App."),
            ("Plongée aujourd’hui", "Votre réservation est aujourd’hui. Ouvrez l’application pour l’heure et les détails."),
            ("今天潜水", "您的预订是今天。请打开应用查看时间和详情。"),
            ("الغوص اليوم", "حجزك اليوم. افتح التطبيق للوقت والتفاصيل.")
        ),
        "A payment dispute was opened on your dive booking. Open the app or contact support.": pack(
            ("Payment dispute", "A payment dispute was opened on your dive booking. Open the app or contact support."),
            ("Спор по оплате", "По оплате брони открыт спор. Откройте приложение или напишите в поддержку."),
            ("Disputa de pago", "Se abrió una disputa sobre el pago de tu reserva. Abre la app o contacta con soporte."),
            ("Zahlungsstreit", "Zu deiner Buchungszahlung wurde ein Streit eröffnet. Öffne die App oder kontaktiere den Support."),
            ("Litige de paiement", "Un litige a été ouvert sur le paiement de votre réservation. Ouvrez l’application ou contactez le support."),
            ("付款争议", "您的潜水预订付款出现争议。请打开应用或联系支持。"),
            ("نزاع على الدفع", "فُتح نزاع على دفعة حجز الغوص. افتح التطبيق أو تواصل مع الدعم.")
        ),
        "Your dive booking payment needs review. Open the app for details or contact support.": pack(
            ("Payment needs review", "Your dive booking payment needs review. Open the app for details or contact support."),
            ("Оплату нужно проверить", "Оплату брони нужно проверить. Подробности в приложении или в поддержке."),
            ("El pago necesita revisión", "El pago de tu reserva necesita revisión. Abre la app o contacta con soporte."),
            ("Zahlung muss geprüft werden", "Die Zahlung deiner Buchung muss geprüft werden. Details in der App oder beim Support."),
            ("Paiement à vérifier", "Le paiement de votre réservation doit être vérifié. Ouvrez l’application ou contactez le support."),
            ("付款需要审核", "您的潜水预订付款需要审核。请打开应用或联系支持。"),
            ("الدفع يحتاج مراجعة", "دفعة حجز الغوص تحتاج مراجعة. افتح التطبيق أو تواصل مع الدعم.")
        ),
        "A diver created a new on-site booking. Open the app to review.": pack(
            ("New on-site booking", "A diver created a new on-site booking. Open the app to review."),
            ("Новая бронь на месте", "Дайвер создал бронь с оплатой на месте. Откройте приложение."),
            ("Nueva reserva en el centro", "Un buceador creó una reserva para pagar en el centro. Ábrela en la app."),
            ("Neue Buchung vor Ort", "Ein Taucher hat eine Buchung mit Zahlung vor Ort erstellt. Öffne die App."),
            ("Nouvelle réservation sur place", "Un plongeur a créé une réservation à payer sur place. Ouvrez l’application."),
            ("新的现场预订", "有潜水员创建了到店支付的预订。请打开应用查看。"),
            ("حجز جديد في الموقع", "أنشأ غواص حجزاً للدفع في الموقع. افتح التطبيق للمراجعة.")
        ),
        "A diver paid for a booking. Open the app to confirm.": pack(
            ("New paid booking", "A diver paid for a booking. Open the app to confirm."),
            ("Новая оплаченная бронь", "Дайвер оплатил бронь. Откройте приложение, чтобы подтвердить."),
            ("Nueva reserva pagada", "Un buceador pagó una reserva. Ábrela en la app para confirmar."),
            ("Neue bezahlte Buchung", "Ein Taucher hat eine Buchung bezahlt. Öffne die App zur Bestätigung."),
            ("Nouvelle réservation payée", "Un plongeur a payé une réservation. Ouvrez l’application pour confirmer."),
            ("新的已付款预订", "有潜水员支付了预订。请打开应用确认。"),
            ("حجز مدفوع جديد", "دفع غواص ثمن حجز. افتح التطبيق للتأكيد.")
        ),
        "A diver paid for a booking (orphan reclaim). Open the app to review.": pack(
            ("New paid booking", "A diver paid for a booking (orphan reclaim). Open the app to review."),
            ("Новая оплаченная бронь", "Оплата брони восстановлена. Откройте приложение, чтобы проверить."),
            ("Nueva reserva pagada", "Se recuperó el pago de una reserva. Ábrela en la app para revisarla."),
            ("Neue bezahlte Buchung", "Eine Buchungszahlung wurde wiederhergestellt. Öffne die App zur Prüfung."),
            ("Nouvelle réservation payée", "Le paiement d’une réservation a été rétabli. Ouvrez l’application pour le vérifier."),
            ("新的已付款预订", "一笔预订付款已恢复。请打开应用查看。"),
            ("حجز مدفوع جديد", "استُعيدت دفعة حجز. افتح التطبيق للمراجعة.")
        ),
        "A booking payment was refunded (Dashboard/API). Open the app to review.": pack(
            ("Booking refunded", "A booking payment was refunded (Dashboard/API). Open the app to review."),
            ("Возврат по брони", "Оплата брони возвращена. Откройте приложение, чтобы проверить."),
            ("Reserva reembolsada", "Se reembolsó el pago de una reserva. Ábrela en la app para revisarla."),
            ("Buchung erstattet", "Eine Buchungszahlung wurde erstattet. Öffne die App zur Prüfung."),
            ("Réservation remboursée", "Le paiement d’une réservation a été remboursé. Ouvrez l’application pour le vérifier."),
            ("预订已退款", "一笔预订付款已退回。请打开应用查看。"),
            ("تم رد مبلغ الحجز", "أُعيدت دفعة حجز. افتح التطبيق للمراجعة.")
        ),
        "A card payment failed and the booking was cancelled. Open the app to review.": pack(
            ("Booking payment failed", "A card payment failed and the booking was cancelled. Open the app to review."),
            ("Оплата брони не прошла", "Оплата картой не прошла, бронь отменена. Откройте приложение."),
            ("Falló el pago de la reserva", "El pago con tarjeta falló y la reserva se canceló. Ábrela en la app."),
            ("Buchungszahlung fehlgeschlagen", "Die Kartenzahlung ist fehlgeschlagen und die Buchung wurde storniert. Öffne die App."),
            ("Paiement de la réservation échoué", "Le paiement par carte a échoué et la réservation a été annulée. Ouvrez l’application."),
            ("预订付款失败", "银行卡付款失败，预订已取消。请打开应用查看。"),
            ("فشل دفع الحجز", "فشل الدفع بالبطاقة وأُلغي الحجز. افتح التطبيق.")
        ),
        "A mismatched card payment was automatically refunded. Open the app for details.": pack(
            ("Booking payment auto-refunded", "A mismatched card payment was automatically refunded. Open the app for details."),
            ("Оплата брони возвращена автоматически", "Несовпавший платёж картой возвращён автоматически. Подробности в приложении."),
            ("Pago de la reserva reembolsado automáticamente", "Un pago con tarjeta que no coincidía se reembolsó solo. Revisa la app."),
            ("Buchungszahlung automatisch erstattet", "Eine nicht passende Kartenzahlung wurde automatisch erstattet. Details in der App."),
            ("Paiement de réservation remboursé automatiquement", "Un paiement par carte qui ne correspondait pas a été remboursé automatiquement. Ouvrez l’application."),
            ("预订付款已自动退回", "一笔不匹配的银行卡付款已自动退回。请打开应用查看详情。"),
            ("أُعيدت دفعة الحجز تلقائياً", "أُعيد تلقائياً دفع بطاقة غير مطابق. افتح التطبيق للتفاصيل.")
        ),
        "A Stripe dispute was opened on a booking payment. Open the app for ops review.": pack(
            ("Booking payment disputed", "A Stripe dispute was opened on a booking payment. Open the app for ops review."),
            ("Спор по оплате брони", "По оплате брони открыт спор. Откройте приложение для проверки."),
            ("Disputa del pago de la reserva", "Se abrió una disputa sobre el pago de una reserva. Ábrela en la app."),
            ("Streit zur Buchungszahlung", "Zu einer Buchungszahlung wurde ein Streit eröffnet. Öffne die App."),
            ("Litige sur un paiement de réservation", "Un litige a été ouvert sur le paiement d’une réservation. Ouvrez l’application."),
            ("预订付款出现争议", "一笔预订付款出现争议。请打开应用查看。"),
            ("نزاع على دفعة حجز", "فُتح نزاع على دفعة حجز. افتح التطبيق للمراجعة.")
        ),
        "A booking payment was flagged for review. Open the app for details.": pack(
            ("Booking payment needs review", "A booking payment was flagged for review. Open the app for details."),
            ("Оплату брони нужно проверить", "Оплата брони отмечена для проверки. Подробности в приложении."),
            ("El pago de la reserva necesita revisión", "Un pago de reserva quedó marcado para revisión. Ábrelo en la app."),
            ("Buchungszahlung muss geprüft werden", "Eine Buchungszahlung wurde zur Prüfung markiert. Details in der App."),
            ("Paiement de réservation à vérifier", "Un paiement de réservation a été signalé pour vérification. Ouvrez l’application."),
            ("预订付款需要审核", "一笔预订付款被标为待审核。请打开应用查看详情。"),
            ("دفعة الحجز تحتاج مراجعة", "تم تعليم دفعة حجز للمراجعة. افتح التطبيق للتفاصيل.")
        ),
    ]

    private static func pack(
        _ en: (String, String),
        _ ru: (String, String),
        _ es: (String, String),
        _ de: (String, String),
        _ fr: (String, String),
        _ zh: (String, String),
        _ ar: (String, String)
    ) -> [String: (String, String)] {
        ["en": en, "ru": ru, "es": es, "de": de, "fr": fr, "zh": zh, "ar": ar]
    }
}
