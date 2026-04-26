package com.app.terminalemulator;

public class TerminalBuffer {
    private Cell[][] mCells;
    private int mRows;
    private int mCols;

    public static class Cell {
        public char character;
        public int foreground;
        public int background;
        public boolean bold;
        public boolean underline;
        public boolean placeholder;   // true 表示该格子是宽字符的占位格子

        public Cell() {
            character = ' ';
            foreground = TerminalEmulator.Color.WHITE;
            background = TerminalEmulator.Color.BLACK;
            bold = false;
            underline = false;
            placeholder = false;
        }
    }

    public TerminalBuffer(int rows, int cols) {
        mRows = rows;
        mCols = cols;
        mCells = new Cell[rows][cols];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                mCells[r][c] = new Cell();
            }
        }
    }

    public void resize(int rows, int cols) {
        Cell[][] newCells = new Cell[rows][cols];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (r < mRows && c < mCols) {
                    newCells[r][c] = mCells[r][c];
                } else {
                    newCells[r][c] = new Cell();
                }
            }
        }
        mCells = newCells;
        mRows = rows;
        mCols = cols;
    }

    /**
     * 设置普通字符（单格），清除占位标记
     */
    public void setChar(int row, int col, char ch, int fg, int bg, boolean bold, boolean underline) {
        if (row >= 0 && row < mRows && col >= 0 && col < mCols) {
            Cell cell = mCells[row][col];
            cell.character = ch;
            cell.foreground = fg;
            cell.background = bg;
            cell.bold = bold;
            cell.underline = underline;
            cell.placeholder = false;   // 非占位格
        }
    }

    /**
     * 设置宽字符（占用两格）
     * @return 是否成功写入（若位于最后一列则退化为普通字符）
     */
    public void setWideChar(int row, int col, char ch, int fg, int bg, boolean bold, boolean underline) {
        if (row < 0 || row >= mRows || col < 0 || col >= mCols) {
            return;
        }
        // 位于最后一列，无法完整显示，退化为普通字符
        if (col == mCols - 1) {
            setChar(row, col, ch, fg, bg, bold, underline);
            return;
        }
        // 第一格：正常字符
        setChar(row, col, ch, fg, bg, bold, underline);
        // 第二格：占位格
        Cell second = mCells[row][col + 1];
        second.character = '\0';        // 不可见字符
        second.foreground = fg;
        second.background = bg;
        second.bold = bold;
        second.underline = underline;
        second.placeholder = true;     // 标记为占位
    }

    public Cell getCell(int row, int col) {
        if (row >= 0 && row < mRows && col >= 0 && col < mCols) {
            return mCells[row][col];
        }
        return null;
    }

    public void clear() {
        for (int r = 0; r < mRows; r++) {
            for (int c = 0; c < mCols; c++) {
                mCells[r][c] = new Cell();   // placeholder 默认为 false
            }
        }
    }

    public void scrollUp() {
        for (int r = 0; r < mRows - 1; r++) {
            System.arraycopy(mCells[r + 1], 0, mCells[r], 0, mCols);
        }
        for (int c = 0; c < mCols; c++) {
            mCells[mRows - 1][c] = new Cell();
        }
    }

    public int getRows() {
        return mRows;
    }

    public int getCols() {
        return mCols;
    }

    /**
     * 获取有内容的行数（从底部向上第一个非空行）
     */
    public int getContentRows() {
        for (int r = mRows - 1; r >= 0; r--) {
            for (int c = 0; c < mCols; c++) {
                Cell cell = mCells[r][c];
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    return r + 1;
                }
            }
        }
        return 0;
    }

    /**
     * 检查指定行是否有内容（忽略占位格）
     */
    public boolean hasContent(int row) {
        if (row < 0 || row >= mRows) return false;
        for (int c = 0; c < mCols; c++) {
            Cell cell = mCells[row][c];
            if (cell != null && cell.character != ' ' && !cell.placeholder) {
                return true;
            }
        }
        return false;
    }

    // ========== 纯文本获取方法（自动跳过占位格） ==========
    public String getRowText(int row) {
        if (row < 0 || row >= mRows) return null;
        StringBuilder sb = new StringBuilder();
        for (int col = 0; col < mCols; col++) {
            Cell cell = mCells[row][col];
            if (cell != null && !cell.placeholder) {
                sb.append(cell.character);
            }
        }
        return sb.toString();
    }

    public String getRowTextTrimmed(int row) {
        String text = getRowText(row);
        if (text == null) return null;
        int end = text.length() - 1;
        while (end >= 0 && text.charAt(end) == ' ') end--;
        return end < 0 ? "" : text.substring(0, end + 1);
    }

    public String getRowTextTrim(int row) {
        String text = getRowText(row);
        return text == null ? null : text.trim();
    }

    public String getRowNonSpaceText(int row) {
        if (row < 0 || row >= mRows) return null;
        StringBuilder sb = new StringBuilder();
        for (int col = 0; col < mCols; col++) {
            Cell cell = mCells[row][col];
            if (cell != null && cell.character != ' ' && !cell.placeholder) {
                sb.append(cell.character);
            }
        }
        return sb.toString();
    }

    public String getRowTextRange(int row, int startCol, int endCol) {
        if (row < 0 || row >= mRows || startCol < 0 || startCol >= mCols) return null;
        if (endCol < 0 || endCol >= mCols) endCol = mCols - 1;
        if (startCol > endCol) return null;
        StringBuilder sb = new StringBuilder();
        for (int col = startCol; col <= endCol; col++) {
            Cell cell = mCells[row][col];
            if (cell != null && !cell.placeholder) {
                sb.append(cell.character);
            }
        }
        return sb.toString();
    }

    public char[] getRowChars(int row) {
        if (row < 0 || row >= mRows) return null;
        // 先统计可见字符个数
        int count = 0;
        for (int col = 0; col < mCols; col++) {
            Cell cell = mCells[row][col];
            if (cell != null && !cell.placeholder) {
                count++;
            }
        }
        char[] chars = new char[count];
        int idx = 0;
        for (int col = 0; col < mCols; col++) {
            Cell cell = mCells[row][col];
            if (cell != null && !cell.placeholder) {
                chars[idx++] = cell.character;
            }
        }
        return chars;
    }

    public Cell[] getRowCells(int row) {
        if (row < 0 || row >= mRows) return null;
        Cell[] rowCells = new Cell[mCols];
        System.arraycopy(mCells[row], 0, rowCells, 0, mCols);
        return rowCells;
    }

    public RowContent getRowContent(int row) {
        if (row < 0 || row >= mRows) return null;
        return new RowContent(row);
    }

    public class RowContent {
        private int row;
        private String text;
        private Cell[] cells;

        public RowContent(int row) {
            this.row = row;
            this.cells = new Cell[mCols];
            System.arraycopy(mCells[row], 0, this.cells, 0, mCols);
            // 构建纯文本时跳过占位格
            StringBuilder sb = new StringBuilder();
            for (Cell cell : cells) {
                if (cell != null && !cell.placeholder) {
                    sb.append(cell.character);
                }
            }
            this.text = sb.toString();
        }

        public int getRow() { return row; }
        public String getText() { return text; }
        public String getTrimmedText() { return text.trim(); }
        public String getTextWithoutTrailingSpaces() {
            int end = text.length() - 1;
            while (end >= 0 && text.charAt(end) == ' ') end--;
            return end >= 0 ? text.substring(0, end + 1) : "";
        }
        public Cell getCell(int col) {
            return (col >= 0 && col < mCols) ? cells[col] : null;
        }
        public Cell[] getCells() {
            Cell[] copy = new Cell[mCols];
            System.arraycopy(cells, 0, copy, 0, mCols);
            return copy;
        }
        public boolean isEmpty() {
            for (Cell cell : cells) {
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    return false;
                }
            }
            return true;
        }
        public int getFirstNonSpaceColumn() {
            for (int col = 0; col < mCols; col++) {
                Cell cell = cells[col];
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    return col;
                }
            }
            return -1;
        }
        public int getLastNonSpaceColumn() {
            for (int col = mCols - 1; col >= 0; col--) {
                Cell cell = cells[col];
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    return col;
                }
            }
            return -1;
        }
        public String getNonSpaceText() {
            StringBuilder sb = new StringBuilder();
            for (Cell cell : cells) {
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    sb.append(cell.character);
                }
            }
            return sb.toString();
        }
    }

    public String[] getRowsText(int startRow, int endRow) {
        if (startRow < 0 || startRow >= mRows) return null;
        if (endRow < 0 || endRow >= mRows) endRow = mRows - 1;
        if (startRow > endRow) return null;
        int rowCount = endRow - startRow + 1;
        String[] rows = new String[rowCount];
        for (int i = 0; i < rowCount; i++) {
            rows[i] = getRowText(startRow + i);
        }
        return rows;
    }

    public String[] getRowsTextTrimmed(int startRow, int endRow) {
        String[] rows = getRowsText(startRow, endRow);
        if (rows == null) return null;
        String[] trimmed = new String[rows.length];
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i];
            int end = row.length() - 1;
            while (end >= 0 && row.charAt(end) == ' ') end--;
            trimmed[i] = end >= 0 ? row.substring(0, end + 1) : "";
        }
        return trimmed;
    }

    public String[] getAllRowsText() {
        return getRowsText(0, mRows - 1);
    }

    public String[] getAllRowsTextTrimmed() {
        return getRowsTextTrimmed(0, mRows - 1);
    }

    public String getBufferText() {
        StringBuilder sb = new StringBuilder();
        for (int row = 0; row < mRows; row++) {
            sb.append(getRowText(row));
            if (row < mRows - 1) sb.append('\n');
        }
        return sb.toString();
    }

    public String getBufferTextTrimmed() {
        StringBuilder sb = new StringBuilder();
        for (int row = 0; row < mRows; row++) {
            String trimmed = getRowTextTrimmed(row);
            if (trimmed != null && trimmed.length() > 0) {
                sb.append(trimmed);
                if (row < mRows - 1 && hasContent(row + 1)) {
                    sb.append('\n');
                }
            }
        }
        return sb.toString();
    }
}