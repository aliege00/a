package com.slayt.uretici

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Sayfaları kendi ürettiğimiz OOXML ile PPTX dosyasına yazar.
 * 1280x720 tasarım birimi = 13.333 x 7.5 inç sunum (1 birim = 9525 EMU).
 */
object PptxExporter {
    private const val EMU = 9525L
    private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val CT_NS = "http://schemas.openxmlformats.org/package/2006/content-types"
    private const val XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"

    fun write(pages: List<FittedSlide>, out: OutputStream) {
        if (pages.isEmpty()) return
        val zip = ZipOutputStream(out)

        fun put(name: String, content: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        // Fotoğrafları topla: her farklı dosya için bir medya numarası.
        val mediaPaths = pages.mapNotNull { it.imagePath }.filter { File(it).exists() }.distinct()
        val media = LinkedHashMap<String, Int>()
        mediaPaths.forEachIndexed { i, path -> media[path] = i + 1 }

        put("[Content_Types].xml", contentTypes(pages.size, mediaPaths))
        put("_rels/.rels", rootRels())
        put("ppt/presentation.xml", presentation(pages.size))
        put("ppt/_rels/presentation.xml.rels", presentationRels(pages.size))
        put("ppt/slideMasters/slideMaster1.xml", slideMaster())
        put("ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRels())
        put("ppt/slideLayouts/slideLayout1.xml", slideLayout())
        put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRels())
        put("ppt/theme/theme1.xml", theme())

        mediaPaths.forEach { path ->
            val index = media.getValue(path)
            val ext = extensionOf(path)
            zip.putNextEntry(ZipEntry("ppt/media/image$index.$ext"))
            File(path).inputStream().use { input -> input.copyTo(zip) }
            zip.closeEntry()
        }

        pages.forEachIndexed { i, page ->
            val n = i + 1
            val imageIndex = page.imagePath?.let { media[it] }
            val imageExt = page.imagePath?.takeIf { imageIndex != null }?.let(::extensionOf)
            put("ppt/slides/slide$n.xml", slideXml(page, imageIndex != null))
            val imageRel = if (imageIndex != null && imageExt != null) {
                "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/image$imageIndex.$imageExt\"/>"
            } else ""
            put(
                "ppt/slides/_rels/slide$n.xml.rels",
                "$XML_HEAD<Relationships xmlns=\"$REL_NS\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                    imageRel +
                    "</Relationships>",
            )
        }
        zip.finish()
        zip.flush()
    }

    private fun extensionOf(path: String): String {
        val ext = path.substringAfterLast('.', "jpg").lowercase()
        return if (ext == "png") "png" else "jpg"
    }

    private fun contentTypes(slideCount: Int, mediaPaths: List<String>): String {
        val slides = (1..slideCount).joinToString("") {
            "<Override PartName=\"/ppt/slides/slide$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
        }
        val exts = mediaPaths.map(::extensionOf).distinct()
        val imageDefaults = buildString {
            if ("jpg" in exts) append("<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>")
            if ("png" in exts) append("<Default Extension=\"png\" ContentType=\"image/png\"/>")
        }
        return "$XML_HEAD<Types xmlns=\"$CT_NS\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            imageDefaults +
            "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
            "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
            "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
            "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
            slides +
            "</Types>"
    }

    private fun rootRels(): String =
        "$XML_HEAD<Relationships xmlns=\"$REL_NS\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>" +
            "</Relationships>"

    private fun presentation(slideCount: Int): String {
        val ids = (1..slideCount).joinToString("") { "<p:sldId id=\"${255 + it}\" r:id=\"rId${it + 1}\"/>" }
        return "$XML_HEAD<p:presentation xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\">" +
            "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>" +
            "<p:sldIdLst>$ids</p:sldIdLst>" +
            "<p:sldSz cx=\"12192000\" cy=\"6858000\"/>" +
            "<p:notesSz cx=\"6858000\" cy=\"9144000\"/>" +
            "</p:presentation>"
    }

    private fun presentationRels(slideCount: Int): String {
        val slides = (1..slideCount).joinToString("") {
            "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide$it.xml\"/>"
        }
        return "$XML_HEAD<Relationships xmlns=\"$REL_NS\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>" +
            slides +
            "</Relationships>"
    }

    private fun slideMaster(): String =
        "$XML_HEAD<p:sldMaster xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\">" +
            "<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"000000\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>" +
            spTree("") +
            "</p:cSld>" +
            "<p:clrMap bg1=\"dk1\" tx1=\"lt1\" bg2=\"dk2\" tx2=\"lt2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
            "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>" +
            "</p:sldMaster>"

    private fun slideMasterRels(): String =
        "$XML_HEAD<Relationships xmlns=\"$REL_NS\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/>" +
            "</Relationships>"

    private fun slideLayout(): String =
        "$XML_HEAD<p:sldLayout xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\" type=\"blank\" preserve=\"1\">" +
            "<p:cSld name=\"Blank\">" +
            spTree("") +
            "</p:cSld>" +
            "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>" +
            "</p:sldLayout>"

    private fun slideLayoutRels(): String =
        "$XML_HEAD<Relationships xmlns=\"$REL_NS\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/>" +
            "</Relationships>"

    private fun theme(): String {
        val fills = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>".repeat(3)
        val lines = ("<a:ln w=\"9525\" cap=\"flat\" cmpd=\"sng\" algn=\"ctr\">" +
            "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:prstDash val=\"solid\"/></a:ln>").repeat(3)
        val effects = "<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3)
        return "$XML_HEAD<a:theme xmlns:a=\"$NS_A\" name=\"Slayt\">" +
            "<a:themeElements>" +
            "<a:clrScheme name=\"Slayt\">" +
            "<a:dk1><a:srgbClr val=\"000000\"/></a:dk1><a:lt1><a:srgbClr val=\"FFFFFF\"/></a:lt1>" +
            "<a:dk2><a:srgbClr val=\"0E2A52\"/></a:dk2><a:lt2><a:srgbClr val=\"F2F2F2\"/></a:lt2>" +
            "<a:accent1><a:srgbClr val=\"2F7DF6\"/></a:accent1><a:accent2><a:srgbClr val=\"0E2A52\"/></a:accent2>" +
            "<a:accent3><a:srgbClr val=\"8BB8FF\"/></a:accent3><a:accent4><a:srgbClr val=\"5A6B85\"/></a:accent4>" +
            "<a:accent5><a:srgbClr val=\"A6C8FF\"/></a:accent5><a:accent6><a:srgbClr val=\"334E7A\"/></a:accent6>" +
            "<a:hlink><a:srgbClr val=\"2F7DF6\"/></a:hlink><a:folHlink><a:srgbClr val=\"8BB8FF\"/></a:folHlink>" +
            "</a:clrScheme>" +
                                "<a:fontScheme name=\"Slayt\">" +
            "<a:majorFont><a:latin typeface=\"${escape(SlaytFont.current.pptxName)}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont>" +
            "<a:minorFont><a:latin typeface=\"${escape(SlaytFont.current.pptxName)}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont>" +
            "</a:fontScheme>" +
            "<a:fmtScheme name=\"Slayt\">" +
            "<a:fillStyleLst>$fills</a:fillStyleLst>" +
            "<a:lnStyleLst>$lines</a:lnStyleLst>" +
            "<a:effectStyleLst>$effects</a:effectStyleLst>" +
            "<a:bgFillStyleLst>$fills</a:bgFillStyleLst>" +
            "</a:fmtScheme>" +
            "</a:themeElements>" +
            "</a:theme>"
    }

    private fun spTree(shapes: String): String =
        "<p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>" +
            "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>" +
            shapes +
            "</p:spTree>"

    private fun slideXml(page: FittedSlide, hasImage: Boolean): String {
        val font = SlaytFont.current.pptxName
        val shapes = StringBuilder()
        var id = 2
        val accent = hex(page.accent)
        val minimal = page.variant == ThemeVariant.MINIMAL
        val accentSlide = page.variant == ThemeVariant.ACCENT
        // Slayt çizimiyle aynı yumuşak süslemeler (önizleme / PDF / PPTX uyumu).
        if (!minimal) {
            if (accentSlide) {
                shapes.append(rectShape(id++, 0f, 0f, 1280f, 250f, accent, alphaPercent = 14))
            }
            shapes.append(ovalShape(id++, 954f, -204f, 460f, 460f, accent, alphaPercent = if (accentSlide) 12 else 8))
            shapes.append(ovalShape(id++, -144f, 516f, 400f, 400f, accent, alphaPercent = if (accentSlide) 12 else 8))
            shapes.append(ovalShape(id++, 1170f, 12f, 28f, 28f, accent, alphaPercent = if (accentSlide) 60 else 42))
            if (!hasImage) {
                shapes.append(roundRectShape(id++, 52f, 224f, 1176f, 364f, "FFFFFF", alphaPercent = if (accentSlide) 7 else 5, radius = 8000))
            }
        }
        if (page.showBar) {
            shapes.append(roundRectShape(id++, SlideStyle.BAR_X, SlideStyle.BAR_Y, page.barW, SlideStyle.BAR_H, accent, radius = 50000))
        }
        if (page.highlightBox) {
            shapes.append(roundRectShape(id++, 52f, 584f, 1176f, 96f, accent, alphaPercent = 19, radius = 22000))
        }
        var pictureId: Int? = null
        if (hasImage) {
            pictureId = id
            shapes.append(pictureShape(id++, SlideStyle.IMG_X, SlideStyle.IMG_Y, SlideStyle.IMG_W, SlideStyle.IMG_H))
        }
        val blockIds = mutableListOf<Int>()
        for (b in page.blocks) {
            val sz = (b.fontSize * 0.75f * 100).toInt() // tasarım px -> punto (96 dpi -> 72 pt)
            val algn = when (b.align) {
                TextBlock.CENTER -> "ctr"
                TextBlock.RIGHT -> "r"
                else -> "l"
            }
            val bold = if (b.bold) "1" else "0"
            val color = hex(b.color)
            val paras = b.lines.joinToString("") { line ->
                "<a:p><a:pPr algn=\"$algn\"/><a:r>" +
                    "<a:rPr lang=\"tr-TR\" sz=\"$sz\" b=\"$bold\" dirty=\"0\">" +
                    "<a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill><a:latin typeface=\"$font\"/>" +
                    "</a:rPr><a:t>${escape(line)}</a:t></a:r></a:p>"
            }
            blockIds.add(id)
            shapes.append(
                "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Text $id\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr>" +
                    "<p:spPr><a:xfrm><a:off x=\"${(b.x * EMU).toLong()}\" y=\"${(b.y * EMU).toLong()}\"/>" +
                    "<a:ext cx=\"${(b.w * EMU).toLong()}\" cy=\"${(b.h * EMU).toLong()}\"/></a:xfrm>" +
                    "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>" +
                    "<p:txBody><a:bodyPr wrap=\"none\" lIns=\"0\" tIns=\"0\" rIns=\"0\" bIns=\"0\" anchor=\"t\"><a:noAutofit/></a:bodyPr>" +
                    "<a:lstStyle/>$paras</p:txBody></p:sp>",
            )
            id++
        }
        val targetIds = mapOf(
            AnimationTarget.TITLE to blockIds.getOrNull(0),
            AnimationTarget.BODY to blockIds.getOrNull(1),
            AnimationTarget.HIGHLIGHT to blockIds.getOrNull(blockIds.size - 2),
            AnimationTarget.IMAGE to pictureId,
        )
        return "$XML_HEAD<p:sld xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:p=\"$NS_P\">" +
            "<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"000000\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>" +
            spTree(shapes.toString()) +
            "</p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>" +
            transitionXml(page) +
            timingXml(page, targetIds) +
            "</p:sld>"
    }

    /** Slayt geçişi (p:transition); yoksa boş döner. PDF bu bilgiyi kullanmaz. */
    private fun transitionXml(page: FittedSlide): String = when (page.transition) {
        SlideTransition.NONE -> ""
        SlideTransition.FADE -> "<p:transition spd=\"med\"><p:fade/></p:transition>"
        SlideTransition.PUSH -> "<p:transition spd=\"med\"><p:push dir=\"l\"/></p:transition>"
        SlideTransition.WIPE -> "<p:transition spd=\"med\"><p:wipe dir=\"l\"/></p:transition>"
        SlideTransition.ZOOM_SUBTLE -> "<p:transition spd=\"med\"><p:zoom dir=\"in\"/></p:transition>"
    }

    /** Öğe animasyonları (p:timing): hedef şekil kimliğine göre giriş efektleri. */
    private fun timingXml(page: FittedSlide, targetIds: Map<AnimationTarget, Int?>): String {
        val items = page.animations.mapNotNull { a -> targetIds[a.target]?.let { a to it } }
        if (items.isEmpty()) return ""
        var nextId = 3
        val effects = StringBuilder()
        for ((a, spid) in items) {
            val presetId = when (a.preset) {
                AnimationPreset.APPEAR -> 1
                AnimationPreset.FADE_IN -> 10
                AnimationPreset.SLIDE_IN_LEFT, AnimationPreset.SLIDE_IN_UP -> 2
                AnimationPreset.SCALE_IN -> 23
            }
            val subtype = when (a.preset) {
                AnimationPreset.SLIDE_IN_LEFT -> 8
                AnimationPreset.SLIDE_IN_UP -> 4
                else -> 0
            }
            val idPar = nextId++
            val idSet = nextId++
            val idMain = nextId++
            effects.append("<p:par><p:cTn id=\"$idPar\" presetID=\"$presetId\" presetClass=\"entr\" presetSubtype=\"$subtype\" fill=\"hold\" nodeType=\"withEffect\">")
            effects.append("<p:stCondLst><p:cond delay=\"${a.delayMs}\u0022/></p:stCondLst><p:childTnLst>")
            effects.append("<p:set><p:cBhvr><p:cTn id=\"$idSet\" dur=\"1\" fill=\"hold\"><p:stCondLst><p:cond delay=\"0\u0022/></p:stCondLst></p:cTn>")
            effects.append("<p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl><p:attrNameLst><p:attrName>style.visibility</p:attrName></p:attrNameLst></p:cBhvr>")
            effects.append("<p:to><p:strVal val=\"visible\"/></p:to></p:set>")
            val dur = a.durationMs.coerceAtLeast(1)
            when (a.preset) {
                AnimationPreset.APPEAR -> {}
                AnimationPreset.FADE_IN ->
                    effects.append("<p:animEffect transition=\"in\" filter=\"fade\"><p:cBhvr><p:cTn id=\"$idMain\" dur=\"$dur\"><p:stCondLst><p:cond delay=\"0\u0022/></p:stCondLst></p:cTn><p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl></p:cBhvr></p:animEffect>")
                AnimationPreset.SLIDE_IN_LEFT, AnimationPreset.SLIDE_IN_UP -> {
                    val attr = if (a.preset == AnimationPreset.SLIDE_IN_LEFT) "ppt_x" else "ppt_y"
                    val from = if (a.preset == AnimationPreset.SLIDE_IN_LEFT) "#ppt_x-0.15" else "#ppt_y+0.15"
                    effects.append("<p:anim calcmode=\"lin\" valueType=\"num\"><p:cBhvr additive=\"base\"><p:cTn id=\"$idMain\" dur=\"$dur\" fill=\"hold\"><p:stCondLst><p:cond delay=\"0\u0022/></p:stCondLst></p:cTn>")
                    effects.append("<p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl><p:attrNameLst><p:attrName>$attr</p:attrName></p:attrNameLst></p:cBhvr>")
                    effects.append("<p:tavLst><p:tav tm=\"0\"><p:val><p:strVal val=\"$from\"/></p:val></p:tav>")
                    effects.append("<p:tav tm=\"100000\"><p:val><p:strVal val=\"#$attr\"/></p:val></p:tav></p:tavLst></p:anim>")
                }
                AnimationPreset.SCALE_IN ->
                    effects.append("<p:animScale><p:cBhvr><p:cTn id=\"$idMain\" dur=\"$dur\" fill=\"hold\"><p:stCondLst><p:cond delay=\"0\u0022/></p:stCondLst></p:cTn><p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl></p:cBhvr><p:from x=\"80000\" y=\"80000\"/><p:to x=\"100000\" y=\"100000\"/></p:animScale>")
            }
            effects.append("</p:childTnLst></p:cTn></p:par>")
        }
        val idOuter = nextId++
        val idInner = nextId
        return "<p:timing><p:tnLst><p:par><p:cTn id=\"1\" dur=\"indefinite\" restart=\"never\" nodeType=\"tmRoot\"><p:childTnLst>" +
            "<p:seq concurrent=\"1\" nextAc=\"seek\"><p:cTn id=\"2\" dur=\"indefinite\" nodeType=\"mainSeq\"><p:childTnLst>" +
            "<p:par><p:cTn id=\"$idOuter\" fill=\"hold\"><p:stCondLst><p:cond delay=\"indefinite\"/></p:stCondLst><p:childTnLst>" +
            "<p:par><p:cTn id=\"$idInner\" fill=\"hold\"><p:stCondLst><p:cond delay=\"0\"/></p:stCondLst><p:childTnLst>" +
            effects.toString() +
            "</p:childTnLst></p:cTn></p:par></p:childTnLst></p:cTn></p:par>" +
            "</p:childTnLst></p:cTn>" +
            "<p:prevCondLst><p:cond evt=\"onPrev\" delay=\"0\"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:prevCondLst>" +
            "<p:nextCondLst><p:cond evt=\"onNext\" delay=\"0\"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:nextCondLst>" +
            "</p:seq></p:childTnLst></p:cTn></p:par></p:tnLst></p:timing>"
    }

    private fun fillXml(color: String, alphaPercent: Int): String =
        if (alphaPercent >= 100) {
            "<a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill>"
        } else {
            "<a:solidFill><a:srgbClr val=\"$color\"><a:alpha val=\"${alphaPercent * 1000}\"/></a:srgbClr></a:solidFill>"
        }

    private fun rectShape(id: Int, x: Float, y: Float, w: Float, h: Float, color: String, alphaPercent: Int = 100): String =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Shape $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>" +
            "<p:spPr><a:xfrm><a:off x=\"${(x * EMU).toLong()}\" y=\"${(y * EMU).toLong()}\"/>" +
            "<a:ext cx=\"${(w * EMU).toLong()}\" cy=\"${(h * EMU).toLong()}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>" +
            fillXml(color, alphaPercent) + "<a:ln><a:noFill/></a:ln></p:spPr></p:sp>"

    /** Yuvarlatılmış dikdörtgen; [radius] 0..50000 arası ayar değeridir (50000 = tam yuvarlak). */
    private fun roundRectShape(
        id: Int,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: String,
        alphaPercent: Int = 100,
        radius: Int = 12000,
    ): String =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Shape $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>" +
            "<p:spPr><a:xfrm><a:off x=\"${(x * EMU).toLong()}\" y=\"${(y * EMU).toLong()}\"/>" +
            "<a:ext cx=\"${(w * EMU).toLong()}\" cy=\"${(h * EMU).toLong()}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"roundRect\"><a:avLst><a:gd name=\"adj\" fmla=\"val $radius\"/></a:avLst></a:prstGeom>" +
            fillXml(color, alphaPercent) + "<a:ln><a:noFill/></a:ln></p:spPr></p:sp>"

    /** Elips; [x], [y] sol üst köşe, [w], [h] genişlik ve yüksekliktir (tasarım birimi). */
    private fun ovalShape(
        id: Int,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: String,
        alphaPercent: Int = 100,
    ): String =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Shape $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>" +
            "<p:spPr><a:xfrm><a:off x=\"${(x * EMU).toLong()}\" y=\"${(y * EMU).toLong()}\"/>" +
            "<a:ext cx=\"${(w * EMU).toLong()}\" cy=\"${(h * EMU).toLong()}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"ellipse\"><a:avLst/></a:prstGeom>" +
            fillXml(color, alphaPercent) + "<a:ln><a:noFill/></a:ln></p:spPr></p:sp>"

    private fun pictureShape(id: Int, x: Float, y: Float, w: Float, h: Float): String =
        "<p:pic><p:nvPicPr><p:cNvPr id=\"$id\" name=\"Photo $id\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
            "<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
            "<p:spPr><a:xfrm><a:off x=\"${(x * EMU).toLong()}\" y=\"${(y * EMU).toLong()}\"/>" +
            "<a:ext cx=\"${(w * EMU).toLong()}\" cy=\"${(h * EMU).toLong()}\"/></a:xfrm>" +
            "<a:prstGeom prst=\"roundRect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>"

    private fun hex(color: Int): String = String.format("%06X", color and 0xFFFFFF)

    private fun escape(text: String): String {
        val clean = text.replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
        return clean
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
