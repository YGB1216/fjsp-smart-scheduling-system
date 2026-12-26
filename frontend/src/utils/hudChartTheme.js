/**
 * Shared Dark Sci-Fi Industrial HUD configuration for ECharts
 */

export const HUD_COLORS = {
  cyan: '#00E5FF',
  sky: '#0EA5E9',
  amber: '#FFB020',
  orange: '#FF6B00',
  green: '#00E676',
  red: '#FF3B5C',
  slate: '#6E8CAE',
  textMain: '#E6F4FF',
  textMuted: '#7EA2C4',
  gridLine: 'rgba(0, 229, 255, 0.11)',
  axisLine: 'rgba(0, 229, 255, 0.26)',
}

export const HUD_TOOLTIP = {
  backgroundColor: 'rgba(6, 16, 34, 0.94)',
  borderColor: 'rgba(0, 229, 255, 0.48)',
  borderWidth: 1,
  padding: [10, 14],
  textStyle: {
    color: '#E6F4FF',
    fontSize: 12,
    fontFamily: "'JetBrains Mono', 'DIN Alternate', Consolas, monospace",
  },
  extraCssText: 'box-shadow: 0 10px 28px rgba(0, 0, 0, 0.65), 0 0 14px rgba(0, 229, 255, 0.16); backdrop-filter: blur(8px);',
}

export const HUD_LEGEND = {
  textStyle: {
    color: '#9AB8D8',
    fontSize: 11.5,
    fontFamily: "'JetBrains Mono', 'DIN Alternate', Consolas, monospace",
  },
  itemWidth: 14,
  itemHeight: 8,
}

export function hudAxis(overrides = {}) {
  return {
    axisLine: { lineStyle: { color: HUD_COLORS.axisLine } },
    axisTick: { lineStyle: { color: HUD_COLORS.axisLine } },
    axisLabel: {
      color: HUD_COLORS.textMuted,
      fontSize: 11,
      fontFamily: "'JetBrains Mono', 'DIN Alternate', Consolas, monospace",
    },
    nameTextStyle: {
      color: '#8CB0D4',
      fontSize: 11,
      fontFamily: "'JetBrains Mono', 'DIN Alternate', Consolas, monospace",
    },
    splitLine: {
      lineStyle: {
        color: HUD_COLORS.gridLine,
        type: 'dashed',
      },
    },
    ...overrides,
  }
}
