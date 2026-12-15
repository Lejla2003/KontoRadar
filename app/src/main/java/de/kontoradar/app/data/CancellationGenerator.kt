package de.kontoradar.app.data

import java.time.LocalDate

object CancellationGenerator {

    fun buildSubject(contract: ContractItem): String {
        val refPart = if (contract.contractNumber.isNotBlank()) " – Nr. ${contract.contractNumber}" else ""
        return "Kündigung: ${contract.name}$refPart"
    }

    fun buildBody(contract: ContractItem, settings: AppSettings, today: LocalDate = LocalDate.now()): String {
        val name = settings.senderName.ifBlank { "[Dein Name]" }
        val address = settings.senderAddress.ifBlank { "[Deine Anschrift]" }
        val deadline = DeadlineCalculator.compute(contract, today)
        val whenText = when {
            deadline == null -> "fristgerecht zum nächstmöglichen Zeitpunkt"
            else -> "fristgerecht zum ${Fmt.date(deadline.termEnd)}, hilfsweise zum nächstmöglichen Zeitpunkt"
        }
        val refLine = if (contract.contractNumber.isNotBlank()) {
            "Vertrags-/Kundennummer: ${contract.contractNumber}\n"
        } else ""
        val replyTo = settings.senderEmail.ifBlank { "die Absenderadresse dieser E-Mail" }

        return buildString {
            appendLine(name)
            appendLine(address)
            if (settings.senderEmail.isNotBlank()) appendLine(settings.senderEmail)
            appendLine()
            appendLine(contract.provider.ifBlank { contract.name })
            appendLine()
            appendLine(Fmt.date(today))
            appendLine()
            appendLine(buildSubject(contract))
            appendLine()
            appendLine("Sehr geehrte Damen und Herren,")
            appendLine()
            appendLine("hiermit kündige ich meinen Vertrag „${contract.name}“ $whenText.")
            if (refLine.isNotEmpty()) {
                appendLine()
                append(refLine)
            }
            appendLine()
            appendLine("Bitte bestätigen Sie mir den Eingang der Kündigung und das genaue Vertragsende schriftlich an $replyTo.")
            appendLine("Eine bereits erteilte Einzugsermächtigung (SEPA-Lastschriftmandat) widerrufe ich zum Vertragsende.")
            appendLine("Der Nutzung meiner Daten zu Werbezwecken widerspreche ich.")
            appendLine()
            appendLine("Mit freundlichen Grüßen")
            appendLine()
            append(name)
        }
    }
}
