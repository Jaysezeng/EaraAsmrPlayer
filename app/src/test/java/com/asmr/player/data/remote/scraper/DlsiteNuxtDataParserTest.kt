package com.asmr.player.data.remote.scraper

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DlsiteNuxtDataParserTest {

    @Test
    fun parseDlsiteNuxtProduct_extractsFullMetadataAndGallery() {
        val html = sampleNuxtHtml()
        val doc = Jsoup.parse(html, "https://www.dlsite.com/maniax/work/=/product_id/RJ01754678.html?locale=zh_CN")

        assertTrue(hasDlsiteWorkMetadata(doc))

        val product = parseDlsiteNuxtProduct(doc, expectedWorkId = "RJ01754678")
        assertNotNull(product)
        product!!

        assertEquals("RJ01754678", product.productId)
        assertEquals("あまが耳リフレ！", product.workName)
        assertEquals("妄想研究所", product.makerName)
        assertEquals(listOf("みもりあいの", "縁側こより"), product.voiceActors)
        assertEquals("2026-10-31", product.releaseDate)
        assertEquals(4.92, product.ratingValue!!, 0.001)
        assertEquals(626, product.ratingCount)
        assertEquals(1980, product.priceJpy)
        assertEquals(10511, product.dlCount)
        assertEquals(
            "https://img.dlsite.jp/modpub/images2/work/doujin/RJ01755000/RJ01754678_img_main.jpg",
            product.mainImageUrl
        )
        assertEquals(
            listOf(
                "https://img.dlsite.jp/modpub/images2/work/doujin/RJ01755000/RJ01754678_img_smp1.jpg",
                "https://img.dlsite.jp/modpub/images2/parts/RJ01755000/RJ01754678/intro.jpg"
            ),
            product.sampleImageUrls
        )
        assertEquals(
            "https://trial.dlsite.com/doujin/RJ01755000/RJ01754678_trial.zip",
            product.trialDownloadUrl
        )
        assertEquals(listOf("みもりあいの", "縁側こより"), parseCvNames(doc))

        val tags = product.toAlbumTags(doc.selectFirst("html")?.attr("lang"))
        assertEquals(2, tags.size)
        assertEquals("dlsite:genre:497", tags[0].key)
        assertEquals("ASMR", tags[0].displayName("zh"))
        assertEquals("dlsite:genre:496", tags[1].key)
        assertEquals("双声道立体声/人头麦", tags[1].displayName("zh"))
    }

    @Test
    fun hasDlsiteWorkMetadata_rejectsErrorPageWithoutNuxtOrOutline() {
        val doc = Jsoup.parse(
            """<html><body><div class="error_container">404 Not Found</div></body></html>""",
            "https://www.dlsite.com/maniax/work/=/product_id/RJ99999999.html"
        )
        assertFalse(hasDlsiteWorkMetadata(doc))
    }

    @Test
    fun extractFallbackWorkIdsForTrials_prefersNuxtOriginalAndJapaneseEditions() {
        val nuxtJson = """
            [
              ["ShallowReactive", 1],
              {"data": 2},
              ["ShallowReactive", 3],
              {"dlsite-product-RJ01287594": 4},
              {"data": 5},
              {
                "product_id": 6,
                "work_name": 7,
                "translation_info": 8,
                "language_editions": 10
              },
              "RJ01287594",
              "中文版测试作品",
              {"original_workno": 9},
              "RJ01279210",
              [11],
              {"product_id": 12, "display_label": 13, "lang": 14},
              "RJ01279210",
              "日语",
              [15],
              "JPN"
            ]
        """.trimIndent()

        val doc = Jsoup.parse(
            """<html lang="zh-CN"><head></head><body><script type="application/json" id="__NUXT_DATA__">$nuxtJson</script></body></html>""",
            "https://www.dlsite.com/maniax/work/=/product_id/RJ01287594.html?translation=RJ01287595"
        )

        assertEquals(
            listOf("RJ01287594", "RJ01279210"),
            extractFallbackWorkIdsForTrials("RJ01287595", doc)
        )
        assertEquals(
            listOf("RJ01279210"),
            extractFallbackWorkIdsForTrials("RJ01287594", doc)
        )
    }

    @Test
    fun parseCvNames_supportsNuxtDomFallback() {
        val doc = Jsoup.parse(
            """
            <div class="c-productInfoPc">
                <div class="c-productInfo__item">
                    <div class="c-productInfo__key">声优</div>
                    <div class="c-productInfo__value"><a>声优甲</a><a>声优乙</a></div>
                </div>
            </div>
            """.trimIndent()
        )
        assertEquals(listOf("声优甲", "声优乙"), parseCvNames(doc))
    }

    @Test
    fun parsePlaytimeSeconds_handlesMmSsAndHhMmSs() {
        assertEquals(100.0, parsePlaytimeSeconds("01:40"), 0.001)
        assertEquals(3723.0, parsePlaytimeSeconds("1:02:03"), 0.001)
        assertEquals(0.0, parsePlaytimeSeconds(""), 0.001)
        assertEquals(0.0, parsePlaytimeSeconds("invalid"), 0.001)
    }

    private fun sampleNuxtHtml(): String {
        val nuxtJson = """
            [
              ["ShallowReactive", 1],
              {"data": 2},
              ["ShallowReactive", 3],
              {"dlsite-product-RJ01754678": 4},
              {"data": 5},
              {
                "product_id": 6,
                "work_name": 7,
                "description": 8,
                "maker": 9,
                "release_date": 11,
                "dl_count": 12,
                "rating": 13,
                "currency_price": 16,
                "image_main": 18,
                "image_samples": 20,
                "introductions": 23,
                "genres": 28,
                "creators": 35,
                "trials": 45
              },
              "RJ01754678",
              "あまが耳リフレ！",
              "测试简介文本",
              {"maker_name": 10},
              "妄想研究所",
              1793372400,
              10511,
              {"average": 14, "count": 15},
              4.92,
              626,
              {"JPY": 17},
              1980,
              {"original_url": 19},
              "//img.dlsite.jp/modpub/images2/work/doujin/RJ01755000/RJ01754678_img_main.jpg",
              [21],
              {"original_url": 22},
              "//img.dlsite.jp/modpub/images2/work/doujin/RJ01755000/RJ01754678_img_smp1.jpg",
              [24],
              {"body": 25},
              [26],
              {"image_info": 27},
              {"url": 47},
              [29, 32],
              {"genre_key": 30, "genre_name": 31},
              "497",
              "ASMR",
              {"genre_key": 33, "genre_name": 34},
              "496",
              "双声道立体声/人头麦",
              [36, 40],
              {"role": 37, "creators": 38},
              "illust_by",
              [39],
              {"name": 48},
              {"role": 41, "creators": 42},
              "voice_by",
              [43, 44],
              {"name": 49},
              {"name": 50},
              {"url": 46},
              "//trial.dlsite.com/doujin/RJ01755000/RJ01754678_trial.zip",
              "//img.dlsite.jp/modpub/images2/parts/RJ01755000/RJ01754678/intro.jpg",
              "けんたうろす",
              "みもりあいの",
              "縁側こより"
            ]
        """.trimIndent()
        return """<html lang="zh-CN"><head></head><body><h1 id="work_name">あまが耳リフレ！</h1><script type="application/json" id="__NUXT_DATA__">$nuxtJson</script></body></html>"""
    }
}
