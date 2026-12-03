package ru.truckdiag.pro

import org.json.JSONArray
import org.json.JSONObject

data class TruckFile(
    val name: String,
    val path: String,
    val brand: String = "",
    val model: String = "",
    val description: String = "",
    val year: String = "",
    val system: String = ""
)


data class MenuNode(
    val id: String,
    val name: String,
    val children: List<MenuNode> = emptyList(),
    val fileBrand: String = "",
    val fileModel: String = ""
)

val commonSystems = listOf(
    "Двигатель", "КПП / трансмиссия", "ABS / EBS", "Электрика кабины",
    "Электрика двигателя", "Питание и массы", "CAN / диагностические сети",
    "AdBlue / SCR", "Тормозная система", "Приборная панель", "Освещение",
    "Датчики и исполнительные механизмы", "Разъёмы и распиновки", "Общие схемы"
)

val volvoSystems = listOf(
    "Общие схемы", "Двигатель", "КПП / I-Shift", "ABS / EBS",
    "Электрика кабины", "Электрика двигателя", "Питание и массы",
    "CAN / J1939 / J1708", "AdBlue / SCR", "Приборная панель",
    "Освещение", "Датчики и исполнительные механизмы", "Разъёмы и распиновки"
)

fun volvoModelNode(brand: String, model: String): MenuNode {
    // Годы скрыты, но системные разделы сохраняются, чтобы онлайн-файлы оставались доступны.
    val systems = volvoSystems.map { system ->
        MenuNode("system_${brand}_${model}_${system}", system, emptyList(), brand, model)
    }
    return MenuNode("model_${brand}_${model}", model, systems, brand, model)
}

fun ensureVolvoStructure(nodes: List<MenuNode>): List<MenuNode> = nodes.map { node ->
    val children = ensureVolvoStructure(node.children)
    if (node.id.startsWith("model_") && node.fileBrand.isNotBlank() && node.fileModel.isNotBlank() && children.isEmpty()) {
        val systems = (if (node.fileBrand.equals("VOLVO", ignoreCase = true)) volvoSystems else commonSystems).map { system ->
            MenuNode("system_${node.fileBrand}_${node.fileModel}_${system}", system, emptyList(), node.fileBrand, node.fileModel)
        }
        node.copy(children = systems)
    } else if (node.id == "brand_VOLVO" || node.name.equals("VOLVO", ignoreCase = true)) {
        val models = listOf("FH", "FH12", "FH4", "FM", "FMX", "VNL")
        val existing = children.associateBy { it.name }
        node.copy(children = models.map { model ->
            val current = existing[model]
            if (current == null) volvoModelNode("VOLVO", model)
            else volvoModelNode("VOLVO", model).copy(id = current.id, name = current.name, fileBrand = "VOLVO", fileModel = model)
        } + children.filter { it.name !in models })
    } else node.copy(children = children)
}


/** Repair legacy admin-created folder bindings so cloud PDFs remain visible after reopening. */
fun repairMenuFileBindings(nodes: List<MenuNode>, inheritedBrand: String = "", inheritedModel: String = ""): List<MenuNode> =
    nodes.map { node ->
        val custom = node.id.startsWith("node_") && node.fileBrand == node.id && node.fileModel.isBlank()
        val brand = if (custom && inheritedBrand.isNotBlank() && inheritedModel.isNotBlank()) inheritedBrand else node.fileBrand
        val model = if (custom && inheritedBrand.isNotBlank() && inheritedModel.isNotBlank()) inheritedModel else node.fileModel
        node.copy(fileBrand = brand, fileModel = model,
            children = repairMenuFileBindings(node.children, brand.ifBlank { inheritedBrand }, model.ifBlank { inheritedModel }))
    }

fun defaultMenuTree(): List<MenuNode> {
    val brands = linkedMapOf(
        "VOLVO" to listOf("FH", "FH12", "FH4", "FM", "FMX", "VNL"),
        "MAN" to listOf("F2000", "TGA", "TGL", "TGM", "TGS", "TGX"),
        "MERCEDES-BENZ" to listOf("Actros", "Atego", "Axor", "Arocs"),
        "DAF" to listOf("XF", "CF", "LF", "XG"),
        "SCANIA" to listOf("R", "P", "G", "S", "4 Series"),
        "RENAULT" to listOf("Premium", "Magnum", "Kerax", "T"),
        "IVECO" to listOf("EuroCargo", "EuroTech", "Stralis", "S-Way"),
        "KAMAZ" to listOf("65115", "6520", "65117", "5490"),
        "MAZ" to listOf("5440", "6430", "6312"),
        "HINO" to listOf("300", "500", "700"),
        "HYUNDAI" to listOf("HD65", "HD78", "HD120")
    )
    val truckNodes = brands.map { (brand, models) ->
        MenuNode("brand_$brand", brand, models.map { model ->
            if (brand == "VOLVO") volvoModelNode(brand, model)
            else MenuNode("model_${brand}_$model", model, commonSystems.map { system ->
                MenuNode("system_${brand}_${model}_${system}", system, emptyList(), brand, model)
            }, fileBrand = brand, fileModel = model)
        })
    }
    return listOf(
        MenuNode("root_trucks", "Грузовые", truckNodes),
        MenuNode("root_special", "Спецтехника"),
        MenuNode("root_buses", "Автобусы")
    )
}

fun menuToJson(nodes: List<MenuNode>): JSONArray = JSONArray().apply {
    nodes.forEach { node ->
        put(JSONObject().put("id", node.id).put("name", node.name)
            .put("fileBrand", node.fileBrand).put("fileModel", node.fileModel)
            .put("children", menuToJson(node.children)))
    }
}

fun menuFromJson(array: JSONArray): List<MenuNode> = buildList {
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        add(MenuNode(o.optString("id"), o.optString("name"),
            menuFromJson(o.optJSONArray("children") ?: JSONArray()),
            o.optString("fileBrand"), o.optString("fileModel")))
    }
}

fun findMenuNode(nodes: List<MenuNode>, id: String): MenuNode? {
    nodes.forEach { node ->
        if (node.id == id) return node
        findMenuNode(node.children, id)?.let { return it }
    }
    return null
}

fun updateMenuNode(nodes: List<MenuNode>, id: String, transform: (MenuNode) -> MenuNode): List<MenuNode> =
    nodes.map { node ->
        if (node.id == id) transform(node)
        else node.copy(children = updateMenuNode(node.children, id, transform))
    }

fun removeMenuNode(nodes: List<MenuNode>, id: String): List<MenuNode> =
    nodes.filterNot { it.id == id }.map { it.copy(children = removeMenuNode(it.children, id)) }

fun findMenuPath(nodes: List<MenuNode>, id: String, path: List<MenuNode> = emptyList()): List<MenuNode>? {
    nodes.forEach { node ->
        val next = path + node
        if (node.id == id) return next
        findMenuPath(node.children, id, next)?.let { return it }
    }
    return null
}

fun isImage(file: TruckFile): Boolean =
    file.name.substringAfterLast('.', "").lowercase() in
        listOf("jpg", "jpeg", "png", "webp", "bmp", "gif")
