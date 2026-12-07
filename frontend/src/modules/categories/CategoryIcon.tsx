import { categoryIconOption } from './categoryIcons'

interface CategoryIconProps {
  name: string
  size?: number
}

/** Ícone de categoria; decorativo (o nome da categoria aparece ao lado). */
export function CategoryIcon({ name, size = 18 }: CategoryIconProps) {
  const { name: effectiveName, Icon } = categoryIconOption(name)
  return <Icon size={size} aria-hidden="true" data-icon={effectiveName} />
}
