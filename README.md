# Code Editor
Android 代码编辑器

## 功能
- 增量语法高亮
- 代码补全
- 手势缩放
- 撤销/重做
- 搜索文本
- 自动换行
- 文本放大镜
- 高亮显示括号对

## 预览
[//]: # (![Screenshot]&#40;./images/preview.png&#41;)
<div style="display: flex; gap: 10px; flex-wrap: wrap;">
  <!-- <img src="./images/preview.png" alt="预览图1" width="30%"> -->
  <img src="./images/preview.gif" alt="预览图2" width="30%">
</div>

## 项目结构
```
java/
    └── com/
        └── app/
            └── codeeditor/
                ├── CodeEditorActivity.java     # 主UI
                ├── CodeOutputActivity.java     # 输出UI
                ├── Constant.java               # 常量
                ├── CustomEditView.java         # 文本管理、视图渲染
                ├── CustomWebView.java          # html 渲染
                ├── ShortcutToolbarView.java    # 快捷工具栏
                └── SyntaxHighlighter.java      # 代码高亮
```

## Thanks
[js-beautify-java](https://github.com/beautifier/js-beautify-java)
