package app.tessera.core.ui.tessera.icons

import androidx.compose.ui.graphics.vector.ImageVector
import java.lang.reflect.Modifier

fun allTesseraIcons(): Map<String, ImageVector> = TesseraIcons::class.java.declaredMethods
  .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == ImageVector::class.java && !Modifier.isStatic(it.modifiers) }
  .sortedBy { it.name }
  .associate { it.name.removePrefix("get") to it.invoke(TesseraIcons) as ImageVector }
