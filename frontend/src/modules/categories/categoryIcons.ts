import {
  Baby, Briefcase, Car, CircleEllipsis, CirclePlus, Coffee, Dog, Dumbbell, Fuel, Gift, GraduationCap, HeartPulse,
  House, Landmark, PartyPopper, Plane, Receipt, Shirt, ShoppingBag, Smartphone, Sparkles, Tag, TrendingUp, Utensils,
  type LucideIcon,
} from 'lucide-react'

export interface CategoryIconOption {
  /** Nome gravado em categories.icon (nome do ícone no Lucide). */
  name: string
  /** Nome acessível em pt-BR. */
  label: string
  Icon: LucideIcon
}

/** Ícones oferecidos na grade do formulário. Inclui todos os das categorias padrão. */
export const CATEGORY_ICONS: readonly CategoryIconOption[] = [
  { name: 'home', label: 'Casa', Icon: House },
  { name: 'utensils', label: 'Alimentação', Icon: Utensils },
  { name: 'car', label: 'Carro', Icon: Car },
  { name: 'heart-pulse', label: 'Saúde', Icon: HeartPulse },
  { name: 'graduation-cap', label: 'Educação', Icon: GraduationCap },
  { name: 'party-popper', label: 'Festa', Icon: PartyPopper },
  { name: 'shopping-bag', label: 'Compras', Icon: ShoppingBag },
  { name: 'receipt', label: 'Conta', Icon: Receipt },
  { name: 'landmark', label: 'Banco', Icon: Landmark },
  { name: 'circle-ellipsis', label: 'Outros', Icon: CircleEllipsis },
  { name: 'briefcase', label: 'Trabalho', Icon: Briefcase },
  { name: 'sparkles', label: 'Extra', Icon: Sparkles },
  { name: 'trending-up', label: 'Investimento', Icon: TrendingUp },
  { name: 'circle-plus', label: 'Mais', Icon: CirclePlus },
  { name: 'tag', label: 'Etiqueta', Icon: Tag },
  { name: 'gift', label: 'Presente', Icon: Gift },
  { name: 'plane', label: 'Viagem', Icon: Plane },
  { name: 'dog', label: 'Pet', Icon: Dog },
  { name: 'baby', label: 'Bebê', Icon: Baby },
  { name: 'dumbbell', label: 'Academia', Icon: Dumbbell },
  { name: 'smartphone', label: 'Celular', Icon: Smartphone },
  { name: 'fuel', label: 'Combustível', Icon: Fuel },
  { name: 'shirt', label: 'Roupas', Icon: Shirt },
  { name: 'coffee', label: 'Café', Icon: Coffee },
]

export const FALLBACK_ICON = 'tag'

const BY_NAME = new Map(CATEGORY_ICONS.map((option) => [option.name, option]))

/** Opção do ícone pelo nome; nomes desconhecidos viram o ícone genérico. */
export function categoryIconOption(name: string): CategoryIconOption {
  return BY_NAME.get(name) ?? (BY_NAME.get(FALLBACK_ICON) as CategoryIconOption)
}
