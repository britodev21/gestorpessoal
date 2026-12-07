import type { Category } from '../../services/types'

/** Categorias de exemplo para os testes. */
export const moradia: Category = { id: 'c1', name: 'Moradia', type: 'EXPENSE', color: '#1F5F4A', icon: 'home', active: true }
export const salario: Category = { id: 'c2', name: 'Salário', type: 'INCOME', color: '#2E7D5B', icon: 'briefcase', active: true }
export const antiga: Category = { id: 'c3', name: 'Antiga', type: 'EXPENSE', color: '#8A9490', icon: 'tag', active: false }
export const misteriosa: Category = {
  id: 'c4', name: 'Misteriosa', type: 'EXPENSE', color: '#3E7CB1', icon: 'nao-existe', active: true,
}
