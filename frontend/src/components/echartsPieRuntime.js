import { init, use } from 'echarts/core'
import { PieChart } from 'echarts/charts'
import { AriaComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'

use([PieChart, AriaComponent, LegendComponent, TooltipComponent, SVGRenderer])

export { init }
