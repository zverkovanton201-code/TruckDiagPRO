package ru.truckdiag.pro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Functional topology diagram for FH4 2019 power and ground distribution.
 * It deliberately does not claim VIN-specific fuse positions, wire colours,
 * connector pins or fuse ratings.
 */
@Composable
fun Fh4PowerSupplyDiagram() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                "ГРАФИЧЕСКАЯ СХЕМА ПИТАНИЯ И МАСС",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Функциональная топология 24 В. Не заводская схема конкретного VIN.",
                style = MaterialTheme.typography.bodySmall
            )

            PowerNode("АКБ 24 В\nбатарейный блок (+)")
            DiagramArrow("главная силовая линия (+)")
            PowerNode("Выключатель массы / главный выключатель\nесли предусмотрен комплектацией")
            DiagramArrow("защищённая силовая линия (+)")
            PowerNode("Главная защита и распределение питания\nноминалы и расположение — по VIN")
            DiagramArrow("раздельные защищённые ветви")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                PowerNode(
                    "Распределение\nкабины\nлокальные предохранители",
                    Modifier.weight(1f)
                )
                PowerNode(
                    "Распределение\nшасси\nлокальные предохранители",
                    Modifier.weight(1f)
                )
                PowerNode(
                    "Распределение\nдвигателя\nлокальные предохранители",
                    Modifier.weight(1f)
                )
            }
            DiagramArrow("питание потребителей через свои цепи")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                PowerNode(
                    "VECU / панель\nи кабина",
                    Modifier.weight(1f)
                )
                PowerNode(
                    "EBS / TECU\nи шасси",
                    Modifier.weight(1f)
                )
                PowerNode(
                    "EMS / ACM\nи двигатель",
                    Modifier.weight(1f)
                )
            }
            DiagramArrow("обратный ток по массовым проводам")
            PowerNode("Точки массы кабины / шасси / двигателя\nсоединения с рамой и силовыми массами")
            DiagramArrow("общая обратная цепь (−)")
            PowerNode("АКБ 24 В\nбатарейный блок (−)")

            Spacer(Modifier.height(2.dp))
            Text(
                "Проверка под нагрузкой: измерять падение напряжения отдельно на плюсовом участке от АКБ до питания проверяемого блока и на массовом участке от массы блока до минуса АКБ. Точки, соединения и допустимые значения сверять с документацией конкретного VIN.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PowerNode(label: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 10.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun DiagramArrow(label: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
    ) {
        Text("↓", style = MaterialTheme.typography.titleMedium)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Practical voltage-drop test-point guide. Probe locations are functional
 * references only; use the VIN-specific wiring diagram to identify terminals.
 */
@Composable
fun Fh4PowerVoltageDropChecks() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "КОНТРОЛЬНЫЕ ТОЧКИ: ПРОВЕРКА ПИТАНИЯ И МАСС",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Измерения выполнять мультиметром в режиме постоянного напряжения. Цепь должна быть подключена, а проверяемый потребитель — включён или активирован штатным способом.",
                style = MaterialTheme.typography.bodySmall
            )

            PowerNode("ТЕСТ 1 — напряжение батарей\nЩупы: красный на АКБ (+), чёрный на АКБ (−)")
            DiagramArrow("измерить напряжение батарей в покое и при нагрузке")
            PowerNode("Записать исходное напряжение АКБ\nСравнить с напряжением при включённой нагрузке/запуске")

            Spacer(Modifier.height(4.dp))
            PowerNode("ТЕСТ 2 — падение напряжения по плюсу (+)\nКрасный щуп: непосредственно на АКБ (+)\nЧёрный щуп: на подтверждённую точку питания проверяемого блока")
            DiagramArrow("измерять при работающей нагрузке")
            PowerNode("Показание мультиметра = падение на плюсовом участке\nПроверять участок за участком: АКБ → главный выключатель → защита/распределение → питание блока")

            Spacer(Modifier.height(4.dp))
            PowerNode("ТЕСТ 3 — падение напряжения по массе (−)\nКрасный щуп: на подтверждённую точку массы блока\nЧёрный щуп: непосредственно на АКБ (−)")
            DiagramArrow("измерять при той же нагрузке")
            PowerNode("Показание мультиметра = падение на массовом участке\nПроверять: масса блока → соединение/точка массы → рама или двигатель → АКБ (−)")

            Spacer(Modifier.height(4.dp))
            PowerNode("ТЕСТ 4 — локализация плохого контакта\nПереставлять щупы на соседние стороны одного соединения/предохранителя и повторять измерение под нагрузкой")
            DiagramArrow("наибольшее падение указывает на участок для дальнейшей проверки")
            PowerNode("Осмотреть крепёж, коррозию, нагрев, обжим и состояние контактов. После ремонта повторить измерение в тех же условиях.")

            Text(
                "Не задавать универсальный предел падения напряжения: допустимые значения зависят от цепи, тока, длины проводов и требований Volvo. Сравнивать с заводской процедурой для VIN и конкретного блока.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                "Безопасность: не измерять сопротивление на цепи под напряжением; не замыкать щупами соседние контакты; не прокалывать изоляцию без необходимости; не отсоединять разъёмы ECU при включённом питании. Использовать только подтверждённые по схеме контакты.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

