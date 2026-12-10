import io
p = r'D:/Minimax工作区/time-receipt/app/src/main/java/com/timereceipt/app/ui/receipt/PaperTexture.kt'
s = io.open(p, encoding='utf-8').read()
a = 'import androidx.compose.ui.graphics.Path'
assert s.count(a) == 1
s = s.replace(a, 'import androidx.compose.ui.graphics.Paint' + chr(10) + a)
b = '    val bands = PaperSpec.bands(size.height / density)' + chr(10) + '    for (b in bands) {'
assert s.count(b) == 1
s = s.replace(b, '    val bands = PaperSpec.bands(size.height / density)' + chr(10) + '    val bandPaint = Paint()' + chr(10) + '    for (b in bands) {')
c = '        canvas.drawRect(' + chr(10) + '            color = grain.copy(alpha = b.alpha),' + chr(10) + '            topLeft = Offset(0f, b.topDp * density),' + chr(10) + '            size = Size(size.width, b.heightDp * density)' + chr(10) + '        )'
assert s.count(c) == 1
s = s.replace(c, '        bandPaint.color = grain.copy(alpha = b.alpha)' + chr(10) + '        canvas.drawRect(0f, b.topDp * density, size.width, (b.topDp + b.heightDp) * density, bandPaint)')
d = 'canvas.drawPath(path, grain)'
assert s.count(d) == 1
s = s.replace(d, 'canvas.drawPath(path, Paint().apply { color = grain })')
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched ok')