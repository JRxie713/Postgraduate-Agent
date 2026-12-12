"""Export selected Surefire results without copying environment variables or secrets.
Usage: python docs/testing/export_results.py
Python standard library only. Does not run tests.
"""
from pathlib import Path
import argparse
import csv
import html
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/testing"
CLASSES = {
    "JwtSessionTest": "JWT与会话",
    "SecurityChainTest": "真实安全过滤链及角色权限",
    "AuthServiceTest": "密码登录业务",
    "PracticeQuestionSupportTest": "选项解析及判题",
    "PracticeServiceTest": "刷题及错题业务",
    "MockExamServiceTest": "模考业务",
    "LearningCenterTest": "学习中心H2集成",
    "LearningApiTest": "学习中心HTTP契约",
}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--since', type=float, default=0,
                        help='Reject XML reports older than this Unix timestamp')
    parser.add_argument('--include-external', action='store_true',
                        help='Also export application startup, MySQL and infrastructure probes')
    args = parser.parse_args()
    classes = dict(CLASSES)
    if args.include_external:
        classes.update({
            'ScaffoldBackendApplicationTests': '完整应用启动',
            'MySqlLearningCompatibilityTest': '真实MySQL兼容性',
            'InfrastructureSmokeTest': '真实基础服务只读连接',
        })
    scope = ('范围：核心自动化、完整应用启动、真实MySQL兼容性及基础服务只读连接。'
             if args.include_external else '范围：八个核心测试类，不包含完整应用及真实服务检查。')
    rows = []
    summaries = []
    reports = ROOT / "backend/target/surefire-reports"
    for cls, module in classes.items():
        matches = list(reports.glob(f"TEST-*.{cls}.xml"))
        if len(matches) != 1:
            raise SystemExit(f"Missing or ambiguous result: {cls}; run the core suite first")
        if matches[0].stat().st_mtime < args.since:
            raise SystemExit(f"Stale result for {cls}; compilation or execution may have failed")
        suite = ET.parse(matches[0]).getroot()
        counts = {s: 0 for s in ("通过", "失败", "错误", "跳过")}
        for case in suite.findall("testcase"):
            status = "通过"
            if case.find("failure") is not None: status = "失败"
            elif case.find("error") is not None: status = "错误"
            elif case.find("skipped") is not None: status = "跳过"
            counts[status] += 1
            rows.append([f"AUTO-{len(rows)+1:03}", module, cls, case.get("name"),
                         status, case.get("time"), suite.get("timestamp", ""),
                         "BUG-001" if cls == "PracticeQuestionSupportTest" and status == "失败" else ""])
        summaries.append((cls, counts))
    with (OUT / "自动化执行记录.csv").open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["编号", "模块", "测试类", "场景方法", "实际结果", "耗时秒", "Surefire原始时间", "缺陷编号"])
        w.writerows(rows)
    total = {s: sum(c[s] for _, c in summaries) for s in ("通过", "失败", "错误", "跳过")}
    lines = ["# 自动化执行结果", "", "本文件由 export_results.py 从指定测试类的 Surefire XML 生成。",
             scope + "原始时间保留 Surefire 值；无时间属性时留空。", "",
             f"总计 {len(rows)}；通过 {total['通过']}；失败 {total['失败']}；错误 {total['错误']}；跳过 {total['跳过']}。", "",
             "| 测试类 | 通过 | 失败 | 错误 | 跳过 |", "|---|---:|---:|---:|---:|"]
    for cls, c in summaries:
        lines.append(f"| {cls} | {c['通过']} | {c['失败']} | {c['错误']} | {c['跳过']} |")
    (OUT / "自动化执行结果.md").write_text("\n".join(lines)+"\n", encoding="utf-8")
    table = "".join("<tr>"+"".join(f"<td>{html.escape(str(v or ''))}</td>" for v in r)+"</tr>" for r in rows)
    (OUT / "自动化报告.html").write_text(
        '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>课程项目自动化测试报告</title>'
        '<style>body{font:15px system-ui;margin:32px;color:#182333}table{border-collapse:collapse;width:100%}'
        'td,th{border:1px solid #ccd3dc;padding:9px;text-align:left}th{background:#edf2f8}</style>'
        '<h1>课程项目自动化测试报告</h1>'
        f'<p>共 {len(rows)} 项，通过 {total["通过"]}，失败 {total["失败"]}，错误 {total["错误"]}，跳过 {total["跳过"]}。</p>'
        f'<p>{scope}页面验收、端到端中间件业务联动与性能不在此报告内。</p>'
        '<table><thead><tr>'+''.join(f'<th>{s}</th>' for s in ['编号','模块','测试类','场景方法','结果','耗时秒','原始时间','缺陷'])+
        '</tr></thead><tbody>'+table+'</tbody></table></html>', encoding="utf-8")
    print(f"Exported {len(rows)} cases: {total}")

if __name__ == "__main__":
    main()
