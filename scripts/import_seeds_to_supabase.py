#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
ShelfGuard (鲜盾) - 方案 B: 批量清洗并导入开源 69 码商品种子库至 Supabase
数据来源: EricLiuCN/barcode (国内超市 100万条 69 码开源库)
特性:
1. 直接从 ZIP 流式读取解压，不占用额外磁盘空间
2. 字段精简与清洗：过滤非 69 码、乱码、空条码
3. 智能商超类目与货架分区划分（涵盖短保、乳品、零食、酒水、粮油、日化等）
4. 智能推导各品类参考保质期与红/橙/黄三级预警天数
5. 明确标注来源为 [开源种子库]
6. 多线程并发上传（每批 1000 条），支持断点续传与失败重试
"""

import sys
import os
import io
import csv
import json
import time
import zipfile
import urllib.request
import urllib.error
from concurrent.futures import ThreadPoolExecutor, as_completed

try:
    if sys.stdout.encoding.lower() != 'utf-8':
        sys.stdout.reconfigure(encoding='utf-8')
except Exception:
    pass

SUPABASE_URL = os.environ.get("SUPABASE_URL", "").strip().rstrip("/")
SUPABASE_KEY = (
    os.environ.get("SUPABASE_SERVICE_ROLE_KEY", "").strip()
    or os.environ.get("SUPABASE_KEY", "").strip()
)

if not SUPABASE_URL or not SUPABASE_KEY:
    print("[Error] 请先设置环境变量 SUPABASE_URL 和 SUPABASE_SERVICE_ROLE_KEY 后再运行导入脚本。")
    sys.exit(1)

# 常见商超品类分类规则表 (关键词, 货架分区, 默认保质期天数, 红色预警天数, 黄色打折天数)
CATEGORY_RULES = [
    # 1. 短保糕点生鲜 (15天)
    (['月饼', '月餅', '面包', '麵包', '吐司', '蛋糕', '三明治', '蛋挞', '鲜肉', '熟食'], '短保烘焙 [开源种子库]', 15, 3, 5),
    # 2. 乳品饮料 (常温180天/鲜奶常保)
    (['酸奶', '鲜奶', '纯牛奶', '牛奶', '特仑苏', '金典', '冰淇淋', '雪糕', '奶酪', '优酸乳', '乳饮料', '养乐多'], '乳品冷饮 [开源种子库]', 180, 20, 30),
    # 3. 休闲零食 (270天)
    (['饼干', '餅乾', '薯片', '坚果', '堅果', '肉干', '糖果', '巧克力', '果冻', '辣条', '瓜子', '花生', '凤爪', '膨化', '海苔', '点心', '蛋卷', '威化', '果脯'], '休闲零食 [开源种子库]', 270, 15, 25),
    # 4. 酒水饮料 (365天)
    (['可乐', '可樂', '雪碧', '果汁', '绿茶', '綠茶', '红茶', '紅茶', '乌龙茶', '矿泉水', '纯净水', '苏打水', '啤酒', '白酒', '红酒', '葡萄酒', '威士忌', '伏特加', '黄酒', '汽水', '能量饮料'], '酒水饮料 [开源种子库]', 365, 30, 45),
    # 5. 粮油调味 (540天)
    (['酱油', '醬油', '生抽', '老抽', '食醋', '陈醋', '米醋', '食用油', '花生油', '大豆油', '菜籽油', '芝麻油', '香油', '料酒', '味精', '鸡精', '食盐', '细盐', '大米', '挂面', '面粉', '调味', '豆瓣酱', '番茄酱', '蚝油'], '粮油调味 [开源种子库]', 540, 30, 45),
    # 6. 方便速食 (180天)
    (['方便面', '泡面', '拉面', '螺蛳粉', '米线', '自热', '罐头', '八宝粥', '粉丝', '火锅底料'], '方便速食 [开源种子库]', 180, 20, 30),
    # 7. 冲调保健 (540天)
    (['咖啡', '麦片', '燕麦', '奶粉', '蜂蜜', '茶叶', '花茶', '普洱', '铁观音', '芝麻糊', '豆浆粉', '蛋白粉', '维生素'], '冲调保健 [开源种子库]', 540, 30, 45),
    # 8. 日化洗护 (1080天 / 3年)
    (['洗发', '护发', '沐浴', '香皂', '肥皂', '洗衣液', '洗衣粉', '洗洁精', '牙膏', '牙刷', '纸巾', '卷纸', '抽纸', '湿巾', '卫生巾', '洁厕', '洁厕灵', '消毒液', '洗手液', '花露水', '防晒', '面霜', '乳液', '爽肤水', '护肤', '洁面', '护手', '润肤', '健肤', '袪皱', '润唇'], '日化洗护 [开源种子库]', 1080, 45, 60),
]

def classify_product(name: str):
    """根据商品名称智能归类并推导保质期"""
    for kws, cat, days, w_days, d_days in CATEGORY_RULES:
        for kw in kws:
            if kw in name:
                return cat, days, w_days, d_days
    # 默认综合百货 (1年)
    return '综合百货 [开源种子库]', 365, 30, 45

def post_batch(batch: list, max_retries: int = 3) -> tuple[bool, int, str]:
    """推送单个批次到 Supabase REST API (支持冲突更新 merge-duplicates)"""
    url = f"{SUPABASE_URL}/rest/v1/products"
    headers = {
        "apikey": SUPABASE_KEY,
        "Authorization": f"Bearer {SUPABASE_KEY}",
        "Content-Type": "application/json; charset=utf-8",
        "Prefer": "resolution=merge-duplicates"
    }
    data = json.dumps(batch).encode('utf-8')
    req = urllib.request.Request(url, data=data, headers=headers, method='POST')

    for attempt in range(1, max_retries + 1):
        try:
            with urllib.request.urlopen(req, timeout=35) as resp:
                if resp.status in (200, 201):
                    return True, len(batch), ""
        except urllib.error.HTTPError as e:
            err_msg = f"HTTP {e.code}: {e.read().decode('utf-8', errors='ignore')[:100]}"
            if attempt == max_retries:
                return False, 0, err_msg
        except Exception as e:
            err_msg = str(e)
            if attempt == max_retries:
                return False, 0, err_msg
        time.sleep(1.0 * attempt)
    return False, 0, "Unknown failure"

def clean_row(row: list) -> dict | None:
    """精简并规范化单行商品数据"""
    if len(row) < 3:
        return None
    barcode = row[1].strip().replace('"', '')
    name = row[2].strip().replace('"', '')
    spec_raw = row[3].strip().replace('"', '') if len(row) > 3 else ""
    unit_raw = row[4].strip().replace('"', '') if len(row) > 4 else ""

    # 严格校验 13 位标准国内 69 码
    if not (len(barcode) == 13 and barcode.startswith('69') and barcode.isdigit()):
        return None
    # 校验名称合法性
    if not name or len(name) < 2 or '?' in name:
        return None

    # 规格清洗与来源标注
    spec = spec_raw if spec_raw else (unit_raw if unit_raw else "")
    spec_clean = f"{spec[:20]} (开源库)" if spec else "标准 (开源库)"

    # 智能品类与保质期阶梯推导
    cat_zone, shelf_life_days, warn_days, disc_days = classify_product(name)

    return {
        "barcode": barcode,
        "name": name[:60],
        "spec": spec_clean[:35],
        "category_zone": cat_zone,
        "shelf_life_value": shelf_life_days,
        "shelf_life_unit": "DAY",
        "warning_days_before": warn_days,
        "discount_days_before": disc_days,
        "updated_at": int(time.time() * 1000),
        "sync_status": 0
    }

def run_import(zip_path: str, limit: int = 0, batch_size: int = 1000, num_workers: int = 4, start_from: int = 0):
    if not os.path.exists(zip_path):
        print(f"[Error] 压缩包不存在: {zip_path}")
        return

    checkpoint_file = os.path.join(os.path.dirname(zip_path), "import_checkpoint.txt")
    start_index = start_from
    if start_index == 0 and os.path.exists(checkpoint_file):
        try:
            with open(checkpoint_file, 'r') as cf:
                start_index = int(cf.read().strip())
                print(f"[*] 检测到断点，从第 {start_index} 行继续...")
        except Exception:
            start_index = 0

    print("============================================================")
    print("ShelfGuard (鲜盾) - 开源 69 码商品库导入器 (方案 B)")
    print(f"数据源文件: {zip_path}")
    print(f"目标 Supabase: {SUPABASE_URL}")
    print(f"批次大小: {batch_size} | 并发工作线程: {num_workers}")
    if limit > 0:
        print(f"本次计划导入上限: {limit} 条")
    print("============================================================")

    total_read = 0
    total_valid = 0
    total_uploaded = 0
    t_start = time.time()

    with zipfile.ZipFile(zip_path, 'r') as z:
        with z.open('barcodes.csv') as zf:
            f = io.TextIOWrapper(zf, encoding='utf-8', errors='ignore')
            reader = csv.reader(f)
            header = next(reader, None)

            # 跳过已处理行（断点续传）
            if start_index > 0:
                print(f"[*] 正在快速跳过已处理的前 {start_index} 行...")
                for _ in range(start_index):
                    next(reader, None)
                    total_read += 1

            current_batch_dict = {}
            batches_to_upload = []

            with ThreadPoolExecutor(max_workers=num_workers) as executor:
                futures = set()

                for row in reader:
                    total_read += 1
                    item = clean_row(row)
                    if not item:
                        continue
                    total_valid += 1
                    current_batch_dict[item["barcode"]] = item

                    if len(current_batch_dict) >= batch_size:
                        batch = list(current_batch_dict.values())
                        current_batch_dict.clear()

                        # 提交并发任务
                        future = executor.submit(post_batch, batch)
                        futures.add(future)

                        # 控制在飞任务数不超过 2 * num_workers
                        if len(futures) >= num_workers * 2:
                            done_futures = set()
                            for f_done in as_completed(futures):
                                done_futures.add(f_done)
                                success, count, err = f_done.result()
                                if success:
                                    total_uploaded += count
                                else:
                                    print(f"\n[Warning] 批次提交失败: {err}")
                                if len(futures) - len(done_futures) < num_workers:
                                    break
                            futures -= done_futures

                        # 打印进度
                        elapsed = time.time() - t_start
                        speed = total_uploaded / elapsed if elapsed > 0 else 0
                        print(f"\r[处理中] 已读取: {total_read} | 合格: {total_valid} | 已入库: {total_uploaded} | 速度: {speed:.1f} 条/秒", end="", flush=True)

                        # 保存断点
                        if total_read % 10000 == 0:
                            try:
                                with open(checkpoint_file, 'w') as cf:
                                    cf.write(str(total_read))
                            except Exception:
                                pass

                    if limit > 0 and total_valid >= limit:
                        break

                # 提交最后一批
                if current_batch_dict:
                    batch = list(current_batch_dict.values())
                    current_batch_dict.clear()
                    future = executor.submit(post_batch, batch)
                    futures.add(future)

                # 等待剩余任务全部完成
                for f_done in as_completed(futures):
                    success, count, err = f_done.result()
                    if success:
                        total_uploaded += count
                    else:
                        print(f"\n[Warning] 尾批提交失败: {err}")

    elapsed = time.time() - t_start
    print(f"\n\n[OK] 导入流程完成！")
    print(f"总读取行数: {total_read}")
    print(f"合格有效 69 码: {total_valid}")
    print(f"成功入库: {total_uploaded}")
    print(f"总耗时: {elapsed:.1f} 秒 (平均速度: {total_uploaded / elapsed if elapsed > 0 else 0:.1f} 条/秒)")

    # 清理断点文件
    if os.path.exists(checkpoint_file):
        try:
            os.remove(checkpoint_file)
        except Exception:
            pass

if __name__ == "__main__":
    default_zip = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "data",
        "barcodes.csv.zip",
    )
    args = sys.argv[1:]
    env_zip = os.environ.get("SEED_ZIP_PATH", "").strip()

    if env_zip:
        zip_target = env_zip
    elif args and not args[0].isdigit():
        zip_target = args[0]
        args = args[1:]
    else:
        zip_target = default_zip

    if not os.path.isfile(zip_target):
        print(f"[ERROR] 未找到种子数据包: {zip_target}")
        print(
            "用法: python scripts/import_seeds_to_supabase.py [<barcodes.csv.zip路径>] [<limit>] [<workers>] [<start_from>]"
        )
        print("      或通过环境变量 SEED_ZIP_PATH 指定路径。")
        sys.exit(1)

    limit_arg = int(args[0]) if len(args) > 0 else 0
    workers_arg = int(args[1]) if len(args) > 1 else 4
    start_arg = int(args[2]) if len(args) > 2 else 0
    run_import(zip_target, limit=limit_arg, num_workers=workers_arg, start_from=start_arg)
