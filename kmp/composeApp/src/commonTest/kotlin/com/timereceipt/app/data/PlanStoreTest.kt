package com.timereceipt.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 形态 2 · 计划存储单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖规格 §5 的全部规则：唯一 active、deactivate、goalAt（含跨零点）、
 * 文本与小时边界、序列化往返、解析失败降级。
 */
class PlanStoreTest {

    @Test
    fun 新增计划后旧计划自动失效() {
        val store = PlanStore(InMemoryStore())

        val first = store.add("背单词", 9, 12, 1_000L)
        val second = store.add("刷题", 14, 16, 2_000L)

        assertEquals(2, store.list().size, "两条计划都在")
        assertEquals(second.id, store.current()?.id, "只有最新那条是 current")
        assertEquals(false, store.list().first { it.id == first.id }.active, "旧计划被置为不 active")
        assertEquals(true, store.list().first { it.id == second.id }.active, "新计划是 active")
    }

    @Test
    fun 一次只能有一条active计划() {
        val store = PlanStore(InMemoryStore())

        store.add("第一条", 9, 12, 1_000L)
        store.add("第二条", 9, 12, 2_000L)
        store.add("第三条", 9, 12, 3_000L)

        assertEquals(1, store.list().count { it.active }, "任何时刻只能有一条 active")
    }

    @Test
    fun 列表按创建时间倒序() {
        val store = PlanStore(InMemoryStore())

        store.add("最早", 9, 12, 1_000L)
        store.add("最晚", 9, 12, 3_000L)
        store.add("中间", 9, 12, 2_000L)

        assertEquals(
            listOf("最晚", "中间", "最早"),
            store.list().map { it.text },
            "list 按 createdAtMs 倒序"
        )
    }

    @Test
    fun 停用后该计划不再是当前计划但仍留在历史里() {
        val store = PlanStore(InMemoryStore())

        val entry = store.add("背单词", 9, 12, 1_000L)
        store.deactivate(entry.id)

        assertNull(store.current(), "停用后没有当前计划")
        assertEquals(1, store.list().size, "停用不是删除，仍留在历史里")
        assertEquals(false, store.list().first().active, "停用后 active 为 false")
    }

    @Test
    fun 停用不存在的id是空操作() {
        val store = PlanStore(InMemoryStore())
        store.add("背单词", 9, 12, 1_000L)

        store.deactivate("不存在的id")

        assertEquals(1, store.list().size, "不抛异常且不改动已有数据")
        assertTrue(store.current() != null, "当前计划不受影响")
    }

    @Test
    fun goalAt在计划时段内命中() {
        val store = PlanStore(InMemoryStore())
        store.add("背单词", 9, 12, 1_000L)

        assertEquals("背单词", store.goalAt(9), "起始小时命中")
        assertEquals("背单词", store.goalAt(10), "中间小时命中")
        assertEquals("背单词", store.goalAt(12), "结束小时命中（闭区间）")
    }

    @Test
    fun goalAt在计划时段外不命中() {
        val store = PlanStore(InMemoryStore())
        store.add("背单词", 9, 12, 1_000L)

        assertNull(store.goalAt(8), "时段之前不命中")
        assertNull(store.goalAt(13), "时段之后不命中")
    }

    @Test
    fun goalAt在没有active计划时返回null() {
        val store = PlanStore(InMemoryStore())
        assertNull(store.goalAt(10), "没有任何计划时返回 null")
    }

    @Test
    fun goalAt只认当前生效的那条计划() {
        val store = PlanStore(InMemoryStore())

        store.add("背单词", 9, 12, 1_000L)
        assertEquals("背单词", store.goalAt(10), "第一条计划生效时能查到")

        store.add("刷题", 20, 22, 2_000L)

        assertEquals("刷题", store.goalAt(21), "新计划生效")
        assertNull(store.goalAt(10), "旧计划已失效，不再提供目标")
    }

    @Test
    fun 含特殊字符的计划文本能正确往返() {
        val kv = InMemoryStore()
        val store = PlanStore(kv)
        // 特殊字符放在首尾之外：add 会 trim 首尾空白（已另有一例断言）
        val tricky = "引号\"反斜杠\\换行\n制表\t尾"

        store.add(tricky, 9, 12, 1_000L)

        val second = PlanStore(kv)
        assertEquals(tricky, second.current()?.text, "JSON 转义后能原样读回")
    }

    @Test
    fun 计划id唯一不会撞车() {
        val store = PlanStore(InMemoryStore())

        val first = store.add("第一条", 9, 12, 1_000L)
        // 同一毫秒再写一条，id 不能撞车
        val second = store.add("第二条", 9, 12, 1_000L)
        // 停用后再写，同一毫秒，id 仍不能撞车
        store.deactivate(first.id)
        val third = store.add("第三条", 9, 12, 1_000L)

        assertEquals(3, listOf(first.id, second.id, third.id).distinct().size, "三条计划 id 互不相同")
    }

    @Test
    fun goalAt支持跨零点时段() {
        val store = PlanStore(InMemoryStore())
        store.add("夜读", 22, 3, 1_000L)

        assertEquals("夜读", store.goalAt(22), "起始小时命中")
        assertEquals("夜读", store.goalAt(23), "跨零点前命中")
        assertEquals("夜读", store.goalAt(0), "跨零点后命中")
        assertEquals("夜读", store.goalAt(3), "结束小时命中（闭区间）")
        assertNull(store.goalAt(12), "跨点点的中间段不命中")
        assertNull(store.goalAt(4), "结束之后不命中")
    }

    @Test
    fun 空文本被拒绝且不写入() {
        val store = PlanStore(InMemoryStore())

        assertFailsWith<IllegalArgumentException> {
            store.add("", 9, 12, 1_000L)
        }
        assertFailsWith<IllegalArgumentException> {
            store.add("   ", 9, 12, 1_000L)
        }
        assertEquals(0, store.list().size, "非法输入不写入")
    }

    @Test
    fun 超过四十字的文本被拒绝且不写入() {
        val store = PlanStore(InMemoryStore())

        assertFailsWith<IllegalArgumentException> {
            store.add("字".repeat(41), 9, 12, 1_000L)
        }
        assertEquals(0, store.list().size, "非法输入不写入")
    }

    @Test
    fun 四十个字的文本允许写入() {
        val store = PlanStore(InMemoryStore())

        val entry = store.add("字".repeat(40), 9, 12, 1_000L)

        assertEquals(40, entry.text.length, "正好 40 字允许")
    }

    @Test
    fun 文本首尾空格会被去掉() {
        val store = PlanStore(InMemoryStore())

        val entry = store.add("  背单词  ", 9, 12, 1_000L)

        assertEquals("背单词", entry.text, "首尾空格不算内容")
    }

    @Test
    fun 小时越界被拒绝且不写入() {
        val store = PlanStore(InMemoryStore())

        assertFailsWith<IllegalArgumentException> { store.add("背单词", -1, 12, 1_000L) }
        assertFailsWith<IllegalArgumentException> { store.add("背单词", 24, 12, 1_000L) }
        assertFailsWith<IllegalArgumentException> { store.add("背单词", 9, -1, 1_000L) }
        assertFailsWith<IllegalArgumentException> { store.add("背单词", 9, 24, 1_000L) }
        assertEquals(0, store.list().size, "非法输入不写入")
    }

    @Test
    fun 落盘后重新构造store仍能读出() {
        val kv = InMemoryStore()
        val first = PlanStore(kv)
        first.add("背单词", 9, 12, 1_000L)
        first.add("刷题", 20, 22, 2_000L)

        val second = PlanStore(kv)

        assertEquals(2, second.list().size, "两条计划都被读回")
        assertEquals("刷题", second.current()?.text, "当前计划被读回")
        assertEquals("刷题", second.goalAt(21), "当前计划的目标时段仍可查")
        assertNull(second.goalAt(10), "旧计划已失效，不再提供目标")
    }

    @Test
    fun 落盘格式是标准json() {
        val kv = InMemoryStore()
        val store = PlanStore(kv)
        store.add("背单词", 9, 12, 1_000L)

        val raw = kv.getString("soft_plans_v1")

        assertTrue(raw != null && raw.startsWith("{"), "落盘是 JSON 对象")
        assertTrue(raw.contains("\"text\":\"背单词\""), "含中文目标的 JSON 字段")
        assertTrue(raw.contains("\"startHour\":9"), "含数字字段")
    }

    @Test
    fun 落盘数据损坏时降级为空列表不抛异常() {
        val kv = InMemoryStore()
        kv.putString("soft_plans_v1", "{ 这不是合法 JSON")

        val store = PlanStore(kv)

        assertEquals(0, store.list().size, "解析失败降级为空列表")
        assertNull(store.current(), "解析失败时没有当前计划")
        assertNull(store.goalAt(10), "解析失败时查不到目标")
    }

    @Test
    fun 计划走提交通道() {
        val recorder = RecordingStore()
        val store = PlanStore(recorder)

        store.add("背单词", 9, 12, 1_000L)

        assertTrue(recorder.committed.contains("soft_plans_v1"), "计划是用户决策数据，必须同步落盘")
    }
}
