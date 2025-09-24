#!/bin/bash
# 字符串资源一致性验证脚本
# String Resource Consistency Validation Script

echo "🔍 验证小明笔记国际化资源完整性..."
echo "Validating Ming's Note internationalization resource completeness..."
echo

# 定义文件路径
BASE_DIR="/Users/admin/AndroidStudioProjects/MingsNote/app/src/main/res"
MAIN_STRINGS="$BASE_DIR/values/strings.xml"
EN_STRINGS="$BASE_DIR/values-en/strings.xml"
ZH_TW_STRINGS="$BASE_DIR/values-zh-rTW/strings.xml"

# 检查文件是否存在
check_file_exists() {
    if [ ! -f "$1" ]; then
        echo "❌ 错误: 文件不存在 $1"
        echo "❌ Error: File does not exist $1"
        exit 1
    fi
}

echo "📂 检查文件存在性..."
check_file_exists "$MAIN_STRINGS"
check_file_exists "$EN_STRINGS"
check_file_exists "$ZH_TW_STRINGS"
echo "✅ 所有字符串文件存在"
echo

# 统计每个文件的字符串数量
echo "📊 统计字符串条目数量..."
MAIN_COUNT=$(grep -o 'name="[^"]*"' "$MAIN_STRINGS" | wc -l | tr -d ' ')
EN_COUNT=$(grep -o 'name="[^"]*"' "$EN_STRINGS" | wc -l | tr -d ' ')
ZH_TW_COUNT=$(grep -o 'name="[^"]*"' "$ZH_TW_STRINGS" | wc -l | tr -d ' ')

echo "  values/strings.xml (简中):        $MAIN_COUNT 条目"
echo "  values-en/strings.xml (英文):     $EN_COUNT 条目"
echo "  values-zh-rTW/strings.xml (繁中): $ZH_TW_COUNT 条目"
echo

# 检查数量一致性
if [ "$MAIN_COUNT" = "$EN_COUNT" ] && [ "$EN_COUNT" = "$ZH_TW_COUNT" ]; then
    echo "✅ 字符串数量一致: $MAIN_COUNT 条目"
else
    echo "❌ 字符串数量不一致!"
    echo "❌ String counts are inconsistent!"
    exit 1
fi
echo

# 检查key一致性
echo "🔑 检查字符串键名一致性..."

# 提取并排序key
MAIN_KEYS=$(grep -o 'name="[^"]*"' "$MAIN_STRINGS" | sort)
EN_KEYS=$(grep -o 'name="[^"]*"' "$EN_STRINGS" | sort)
ZH_TW_KEYS=$(grep -o 'name="[^"]*"' "$ZH_TW_STRINGS" | sort)

# 对比key
if diff <(echo "$MAIN_KEYS") <(echo "$EN_KEYS") >/dev/null 2>&1; then
    echo "✅ 简中英文键名一致"
else
    echo "❌ 简中英文键名不一致!"
    echo "差异:"
    diff <(echo "$MAIN_KEYS") <(echo "$EN_KEYS") | head -10
fi

if diff <(echo "$MAIN_KEYS") <(echo "$ZH_TW_KEYS") >/dev/null 2>&1; then
    echo "✅ 简中繁中键名一致"
else
    echo "❌ 简中繁中键名不一致!"
    echo "差异:"
    diff <(echo "$MAIN_KEYS") <(echo "$ZH_TW_KEYS") | head -10
fi

echo
echo "🎉 国际化资源验证完成!"
echo "🎉 Internationalization resource validation completed!"

# 检查是否有遗漏的key（可选的详细检查）
if [ "$1" = "--detailed" ]; then
    echo
    echo "🔍 详细分析..."
    echo "检查可能遗漏的常见UI字符串..."

    # 检查是否包含重要的UI字符串
    REQUIRED_KEYS=("app_name" "settings_title" "settings_description" "note_list_title")

    for key in "${REQUIRED_KEYS[@]}"; do
        if grep -q "name=\"$key\"" "$MAIN_STRINGS"; then
            echo "✅ 包含必需key: $key"
        else
            echo "⚠️  缺失重要key: $key"
        fi
    done
fi